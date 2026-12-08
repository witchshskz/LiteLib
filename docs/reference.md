# API 参考

本页覆盖 LiteLib 的公开类型。类型名称与源码保持一致；使用步骤见 [文档目录](README.md)。
参数类型与重载以各条目的源码链接为准。

## LiteLib

[插件入口](../src/main/java/io/github/witch/litelib/LiteLib.java)，由 Paper 创建。
业务插件通过插件依赖使用它的[共享类路径](concepts.md#共享类路径)，无需手动构造此类。

## LiteLibLoader

[Paper Loader](../src/main/java/io/github/witch/litelib/LiteLibLoader.java) 实现
`classloader(PluginClasspathBuilder)`：合并声明、校验并提交 Maven 解析器。
读取失败或无效声明会阻止加载。阶段限制见[共享类路径](concepts.md#共享类路径)。

## LibraryDeclaration

[声明接口](../src/main/java/io/github/witch/litelib/libraries/LibraryDeclaration.java)：
`void declare(LibraryPlan.Builder libraries)`。实现通过 ServiceLoader 发现，公共无参构造器
接收不到插件实例。构建计划的时机见[共享类路径](concepts.md#共享类路径)。

## LibraryPlan

[不可变记录](../src/main/java/io/github/witch/litelib/libraries/LibraryPlan.java)保存
`libraries()`、`repositories()` 和 `exclusions()`；构造时复制并校验集合。
`builder()` 创建构建器，`readYaml(Reader)` 解析声明，错误字段、坐标、仓库或直接版本
冲突抛出 `IllegalArgumentException`。其作用见[共享类路径](concepts.md#共享类路径)。

## Builder

[LibraryPlan 的嵌套构建器](../src/main/java/io/github/witch/litelib/libraries/LibraryPlan.java)：
`library(String)`、`repository(String, String)`、`exclude(String)` 和 `include(LibraryPlan)`
返回自身，`build()` 返回校验后的计划。冲突声明抛出 `IllegalArgumentException`。
计划如何使用见[共享类路径](concepts.md#共享类路径)。

## LibraryRequests

[来源收集器](../src/main/java/io/github/witch/litelib/libraries/LibraryRequests.java)：
`collect(Path pluginsDirectory, Path liteLibJar, LibraryPlan defaults)` 返回合并的计划。
常量 `YAML_RESOURCE` 和 `EXTRA_SOURCES_PROPERTY` 定义资源路径与额外来源属性。
I/O 失败包装为 `UncheckedIOException`，无效 JAR 声明会带上来源。
收集发生在[共享类路径](concepts.md#共享类路径)创建前。

## AutoRegistrar

[发现与注册入口](../src/main/java/io/github/witch/litelib/autoreg/AutoRegistrar.java)。
`create(Class<?> anchor)` 限定自身文件；`create(ClassLoader)`、无参 `create()`
和构造器使用类加载器。`addPackages`、`modifyPackages`、`setScanner`、`filter`、
`modifyFilters` 返回自身。`discover` 返回不可变实例列表，`registerToHandler`
返回注册批次，两者都支持构造工厂。

`isNoArgConstructable(Class<?>)` 查询无参构造器是否可访问，
`tryNoArgConstruct(Class<? extends T>)` 创建实例。无效包名、非静态内部类、构造或工厂
失败会抛出异常；注册失败会回滚并包装为 `IllegalStateException`。
副作用如何撤销见[注册所有权](concepts.md#注册所有权)。

## ClassScanner

[扫描接口](../src/main/java/io/github/witch/litelib/autoreg/ClassScanner.java)：
`Set<Class<?>> scan(ClassLoader loader, Collection<String> packages)`。
实现负责发现类型并避免静态初始化。它参与[注册所有权](concepts.md#注册所有权)中的发现阶段。

## PluginClassScanner

[按锚点扫描](../src/main/java/io/github/witch/litelib/autoreg/impl/PluginClassScanner.java)，
构造器接收 `Class<?> anchor`，`scan` 只读取该类所在的 JAR 或 classes 目录。
实现扫描接口，与[注册所有权](concepts.md#注册所有权)的插件边界对应。

## GuavaClassScanner

[类加载器扫描](../src/main/java/io/github/witch/litelib/autoreg/impl/GuavaClassScanner.java)，
通过 `getInstance()` 取得实例；`scan` 使用 Paper 提供的 Guava。
范围由类加载器决定，插件边界的选择见[注册所有权](concepts.md#注册所有权)。

## RegisterHandler

[注册处理接口](../src/main/java/io/github/witch/litelib/autoreg/RegisterHandler.java)。
`targetType()` 返回处理类型，`register(T)` 处理实例，`unregister(T)` 撤销副作用。
默认 `canHandle(Class<?>)` 检查类型可赋值性，默认注销为空。
处理器需支持撤销部分失败的注册，见[注册所有权](concepts.md#注册所有权)。

## AbstractRegisterHandler

[类型化处理器基类](../src/main/java/io/github/witch/litelib/autoreg/AbstractRegisterHandler.java)。
受保护构造器接收 `Class<T>`，实现最终的 `targetType()`；子类提供注册与必要的注销逻辑。
使用边界见[注册所有权](concepts.md#注册所有权)。

## Registration

[注册批次](../src/main/java/io/github/witch/litelib/autoreg/Registration.java)由注册器返回。
`instances()` 返回不可变列表；`close()` 反序注销一次，可重复调用。
清理失败会继续尝试其他实例，最后抛出包含 suppressed 原因的 `IllegalStateException`。
关闭时机见[注册所有权](concepts.md#注册所有权)。

## CommandInfo

[运行时类型注解](../src/main/java/io/github/witch/litelib/command/CommandInfo.java)。
`name` 必填；`parent` 默认 `BaseCommand.class`，表示根；`description`、
`permission` 默认空字符串，`aliases`、`usage` 默认空数组。
注解描述树结构，执行器由节点配置。生命周期见[注册所有权](concepts.md#注册所有权)。

## BaseCommand

[指令节点基类](../src/main/java/io/github/witch/litelib/command/BaseCommand.java)。
覆盖受保护的 `configure(CommandAPICommand)` 设置参数、补全和执行器；
默认实现为空。构造节点不会注册指令，见[注册所有权](concepts.md#注册所有权)。

## AbstractMainCommand

[按根发现的主指令基类](../src/main/java/io/github/witch/litelib/command/AbstractMainCommand.java)，
泛型 `P extends JavaPlugin`。受保护构造器接收 `P plugin, String... packages`；
`plugin()` 返回所属插件，`createCommand` 提供实例工厂，`configureDiscovery`
扩展发现条件。

最终方法 `register()` 发现当前根的后代并注册，`close()` 清理。
无效生命周期或非主线程调用抛出 `IllegalStateException`，发现、构造与注册错误向上传递。
使用时机见[注册所有权](concepts.md#注册所有权)。

## CommandRegistry

[指令注册器](../src/main/java/io/github/witch/litelib/command/CommandRegistry.java)。
构造器接收所属 `JavaPlugin`；`add(BaseCommand...)`、`addRoot(CommandAPICommand)`、
`scan(Class<?>, String...)` 及工厂重载追加节点，`register()` 校验并发布，均返回自身。
`close()` 清理注册内容。

注册和关闭要求服务端主线程，注册时插件与 CommandAPI 必须已启用。
结构、名称、别名或发布冲突会抛出异常；失败时尝试回滚。
单次使用和自动关闭的含义见[注册所有权](concepts.md#注册所有权)。

## ConfigManager

[配置管理器](../src/main/java/io/github/witch/litelib/config/ConfigManager.java)。
构造器接收 `JavaPlugin`，或 `Path directory, ConfigResources resources`。
`load(String)` 和 `create(String)` 返回句柄，均有校验函数重载；
`get(String)` 取得已注册句柄，`isLoaded(String)` 与 `names()` 查询注册项，
`reloadAll()` 校验并一起更新全部内存文档。

重复注册、未知句柄、路径或回调错误会抛出异常；文件、解析与校验错误由
`ConfigException` 包装。读取与提交的区别见[配置快照](concepts.md#配置快照)。

## ConfigFile

[稳定文件句柄](../src/main/java/io/github/witch/litelib/config/ConfigFile.java)由管理器返回。
`name()`、`path()` 返回规范名称和磁盘路径，`snapshot()` 返回独立 YAML 对象。
`reload()` 重读文件；`save(Consumer<? super YamlConfiguration>)` 编辑后保存，
`save(YamlConfiguration)` 保存传入文档。失败抛出 `ConfigException`，有效内容保持原样。
隔离规则见[配置快照](concepts.md#配置快照)。

## ConfigResources

[资源接口](../src/main/java/io/github/witch/litelib/config/ConfigResources.java)：
`InputStream open(String name) throws IOException`。没有资源时返回 `null`，
管理器负责关闭输入流。资源如何成为文件见[配置快照](concepts.md#配置快照)。

## ConfigException

[配置异常](../src/main/java/io/github/witch/litelib/config/ConfigException.java)继承
`RuntimeException`。`path()` 返回失败路径，`getCause()` 保留原因。
业务插件负责日志和反馈，失败保留旧内容的规则见[配置快照](concepts.md#配置快照)。
