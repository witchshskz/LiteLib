# 配置管理

本页介绍在一个插件的数据目录内加载、保存和重载 YAML。
句柄与内容的区别见[配置快照](concepts.md#配置快照)。

## 加载文件

每个业务插件创建自己的 [ConfigManager](reference.md#configmanager)。
`load` 优先读取现有文件；文件不存在时读取插件 JAR 中的同名 UTF-8 资源，
解析和校验成功后才释放文件。两者都不存在时抛出 [ConfigException](reference.md#configexception)。

[ConfigurationExample.java](../src/docs/java/example/plugin/ConfigurationExample.java)
展示了加载与校验。搭配业务插件中的 `src/main/resources/config.yml` 使用：

```yaml
limits:
  maximum: 10
```

现有文件不会自动合并默认资源或补写字段。需要缺省值时，使用 Bukkit getter 的默认值参数。
首次释放资源会保留原始文本。

数据文件可以使用 `create`：它同样优先读取磁盘文件或资源，两者都不存在时允许创建空 YAML。
两种方法均接受校验函数。同名文件只能注册一次，之后用 `get` 取得原句柄；
`isLoaded` 和 `names` 查询已注册的文件。

文件名必须是相对的 `.yml` 或 `.yaml` 路径。管理器规范化分隔符，拒绝绝对路径、
`..` 和数据目录内的符号链接。它不依赖全局插件实例，也不预设业务文件名。

## 读取与保存

[ConfigFile](reference.md#configfile) 的 `snapshot()` 返回独立的 Bukkit YAML 对象，
修改其值、列表和子节点都不会更改管理器内容。高频事件应缓存读出的业务设置，
在重载成功后刷新，避免反复创建快照。

使用句柄的 `save(Consumer)` 修改新快照并提交，或者用 `save(YamlConfiguration)`
提交已修改的文档。编辑、解析和校验全部成功后才写入磁盘，再发布新内容。
写入使用同目录临时文件，优先原子替换；文件系统不支持时回退为普通替换。

保存保留 Bukkit 支持的头部、块和行内注释，但采用 Bukkit YAML 的格式，
不保证空白、引号或键的原始书写方式。编辑、解析或校验失败时不会写入磁盘；写入失败时
不发布候选内容，并尝试清理临时文件。若普通替换在中途失败，磁盘结果取决于文件系统，
管理器不执行磁盘回滚。此时先检查或恢复文件，再重载；有效内存内容仍保持旧版本。

保存前会检查磁盘文本是否仍与最近载入的版本一致。管理员或其他管理器修改过文件时，
保存失败；调用者应先重载，再重新应用修改。一个管理器内的变更操作顺序执行，
不为其他进程提供文件锁，也不提供跨文件的磁盘写入事务。

## 重载与错误

单个句柄的 `reload()` 先解析并校验，失败时保留旧内容。
[ConfigManager](reference.md#configmanager) 的 `reloadAll()` 先读取并校验全部已注册文件；
任意一份失败，整批内存内容保持不变。重载不会改写磁盘，文件被删除时也不会补回默认资源。

句柄在重载后继续可用，旧快照继续表示旧内容。校验函数通过抛出异常拒绝候选配置；
修改校验对象不会写入缓存或磁盘。资源、校验和编辑回调不能再次调用同一管理器的加载、
保存或重载方法；查询句柄、名称和快照不受此限制。

[ConfigException](reference.md#configexception) 提供受影响的 `path()` 和原始原因。
管理器不自行记录日志，业务插件在启动或重载入口统一处理错误。

## 调用线程与独立使用

所有磁盘操作和回调均在调用线程执行。管理器不创建后台线程、文件监听或自动保存任务。
同一个文件应使用同一管理入口，避免与 Bukkit 的 `getConfig/saveConfig/reloadConfig`
缓存混用。读取的 Bukkit 对象仍需遵守自身的线程要求。

脱离插件实例时，使用接收 `Path` 和 [ConfigResources](reference.md#configresources)
的构造器。资源接口返回输入流，缺少资源时返回 `null`，可抛出 `IOException`；
管理器负责关闭流。此模块复用 Paper 提供的 Bukkit YAML 和 SnakeYAML。
