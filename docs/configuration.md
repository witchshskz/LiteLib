# 配置管理

`io.github.witch.litelib.config` 将配置管理限制在一个插件的数据目录内。每个业务插件创建
自己的 `ConfigManager`，每个文件使用一个稳定的 `ConfigFile` 句柄。管理器不保存全局插件
实例，不预设 Kitbattle 的文件名，也不使用配置对象反向查找文件。

```java
private ConfigManager configs;
private ConfigFile main;
private ConfigFile messages;

@Override
public void onEnable() {
    configs = new ConfigManager(this);
    main = configs.load("config.yml", yaml -> {
        if (!yaml.isInt("limits.kits") || yaml.getInt("limits.kits") < 1) {
            throw new IllegalArgumentException("limits.kits 必须是正整数");
        }
    });
    messages = configs.load("lang/messages.yml");

    int limit = main.snapshot().getInt("limits.kits");
    getLogger().info("套装数量上限: " + limit);
}
```

`load` 优先读取现有文件。文件不存在时，管理器读取业务插件 JAR 中同名的资源，先解析和
校验，再释放文件。资源使用 UTF-8，首次释放保留原始文本。现有文件不会自动合并资源或
补写新字段；需要缺省值时，可以使用 Bukkit getter 的默认值参数。

没有磁盘文件，也没有打包资源时，`load` 抛出 `ConfigException`。需要动态数据文件时，
显式使用 `create`，它允许以空 YAML 创建文件：

```java
ConfigFile data = configs.create("data/statistics.yaml");
data.save(yaml -> yaml.set("wins", yaml.getInt("wins", 0) + 1));
```

`create` 仍会优先读取现有文件或打包资源。两种加载方法都接受校验函数。同名文件只能注册
一次，之后通过 `configs.get("config.yml")` 获取句柄。`isLoaded` 和 `names` 用于查询。
文件名支持相对的 `.yml` 和 `.yaml` 路径；路径分隔符会规范化，绝对路径和 `..` 路径无效。
数据目录内的符号链接及指向目录外的链接路径会被拒绝。

`snapshot()` 返回独立的 `YamlConfiguration`。调用者修改其中的值、列表或子节点，都不会
改动管理器保存的内容。文件句柄在重载后继续可用；此前取得的快照继续表示旧版本。
`snapshot()` 会构建新的 YAML 对象，高频事件中应缓存已读取的业务设置，在重载成功后刷新。

保存时使用文件句柄明确提交目标。可以编辑一份新快照，或保存已经修改的文档：

```java
main.save(yaml -> yaml.set("limits.kits", 8));

YamlConfiguration changed = messages.snapshot();
changed.set("welcome", "欢迎回来");
messages.save(changed);
```

编辑函数、YAML 解析和校验都成功后，管理器才写入文件，再发布新内容。保存使用同目录的
临时文件，并优先采用原子替换；文件系统不支持时回退到普通替换。解析、校验或写入失败
不会发布候选内容，失败的临时文件会尝试清理。Bukkit 的注释解析在读取前启用，因此通过
快照编辑保存时，头部注释、块注释和行内注释可以保留。保存会采用 Bukkit 的 YAML 格式，
不保证原始空白、引号风格或键的书写形式不变。

保存前会检查磁盘文本是否仍与最近载入的版本一致。管理员或另一个管理器修改过文件时，
保存会失败，调用者应先重载并重新应用修改。一个管理器内的变更操作按顺序执行；它不为
其他进程提供文件锁，也不对多份文件执行磁盘写入事务。

重载可以针对一个句柄，也可以覆盖全部已注册文件：

```java
messages.reload();
configs.reloadAll();
```

单文件重载会先完整解析和校验，失败时保留上一次有效内容。`reloadAll()` 会先读取并校验
所有文件；任意一份失败，管理器都保留整批旧内容，避免只更新一部分配置。重载过程中
不会重写磁盘，文件被删除时也不会自动用默认值补回。

校验函数只负责检查候选配置，通过抛出异常拒绝它。校验对象也是独立的，修改它不会写入
文件或缓存。资源、校验和编辑回调中不能再次调用同一管理器的加载、保存或重载方法，
以免嵌套操作覆盖彼此。读取句柄、名称和已有快照不受这个限制。

`ConfigException` 包含受影响的 `path()` 和原始 `getCause()`。管理器不吞掉错误，也不自行
记录日志，业务插件可以在启动或重载命令处统一处理：

```java
try {
    configs.reloadAll();
    // 整批成功后再从句柄构建新的业务设置。
} catch (ConfigException exception) {
    getLogger().log(java.util.logging.Level.SEVERE,
            "配置重载失败: " + exception.path(), exception);
}
```

所有磁盘操作和回调都在调用线程执行。管理器没有后台线程、文件监听器或自动保存任务。
同一配置文件应由同一个入口管理，避免与 `JavaPlugin.getConfig/saveConfig/reloadConfig`
的缓存混用。读取的 Bukkit 对象也应遵守它们自己的线程要求。

需要脱离插件实例使用时，可以显式提供根目录和资源来源：

```java
ConfigManager configs = new ConfigManager(dataDirectory, name -> resourceLoader.getResourceAsStream(name));
```

`ConfigResources` 可以抛出 `IOException`，没有默认资源时返回 `null`。管理器负责关闭返回
的输入流。模块复用 Paper 提供的 Bukkit YAML 和 SnakeYAML，不添加运行时依赖或打包库。
