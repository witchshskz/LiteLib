# LiteLib

LiteLib 为 Paper 1.21.11 插件提供共享 Maven 库、AutoReg、注解驱动的树状指令和配置管理。
构建使用 Java 21 和项目内的 Gradle Wrapper。

配置模块提供每个插件独立的多文件 YAML 管理、校验、显式保存和失败回滚。
接入方式见 [配置管理说明](docs/configuration.md)。

```shell
./gradlew build
./gradlew publishToMavenLocal
```

Windows 使用 `gradlew.bat`。将 `build/libs/LiteLib-1.0-SNAPSHOT.jar` 和
CommandAPI **11.2.0 Paper 版插件**放进服务端的 `plugins/` 目录。LiteLib 不打包
CommandAPI，也不接管它的初始化和关闭。Paper 下载 Maven 库并缓存在服务端的
`libraries/` 目录。JAR 内包含本项目的 `META-INF/LICENSE` 和 `META-INF/NOTICE`。

业务插件在编译时依赖 LiteLib：

```kotlin
repositories {
    mavenLocal { content { includeModule("io.github.witch", "LiteLib") } }
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}
dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT")
    compileOnly("io.github.witch:LiteLib:1.0-SNAPSHOT")
}
```

也可以在业务插件的 `settings.gradle.kts` 中加入 `includeBuild("../LiteLib")`，
直接开发两个仓库。LiteLib 通过 Gradle 元数据和 Maven POM 导出共享库坐标，业务插件
无需再维护 HikariCP、Jedis 和 PostgreSQL JDBC 的版本。Paper API 版本由业务插件自己选择。

业务插件必须在 `paper-plugin.yml` 声明类路径和加载顺序。直接使用 CommandAPI 类型的
插件同时声明 CommandAPI，以免依赖间接的插件类路径传播：

```yaml
dependencies:
  server:
    LiteLib:
      load: BEFORE
      required: true
      join-classpath: true
    CommandAPI:
      load: BEFORE
      required: true
      join-classpath: true
```

LiteLib 自带的库清单位于 `src/main/resources/META-INF/litelib/libraries.yml`。
构建脚本也从这份 YAML 读取导出的编译依赖；修改库版本只改这一处。
Paper 提供的 SLF4J 和 Gson 通过传递依赖排除规则复用。

业务插件可以在自己的 JAR 中加入 `META-INF/litelib/libraries.yml`：

```yaml
libraries:
  - org.apache.commons:commons-math3:3.6.1
repositories:
  company: https://repo.example.org/releases/
exclusions:
  - example:unused-transitive-library
```

`repositories` 和 `exclusions` 可以省略。LiteLib 自动添加 Paper 配置的 Maven Central
镜像，`central` 是保留的仓库 ID。可接受 `group:artifact:version`、带扩展名和
带 classifier 的 Maven 坐标，版本必须固定。相同库声明会去重；同一 artifact 的直接版本
冲突、仓库 ID 对应不同 URL、未知 YAML 字段或错误类型会阻止加载，并报告来源 JAR。
排除规则和仓库对整个共享解析计划生效，传递依赖采用 Maven 的解析规则。

管理员也可以创建 `plugins/LiteLib/libraries.yml` 添加声明，格式相同。消费插件仍需
在自己的构建中添加新增库的 `compileOnly` 依赖；运行时声明不参与 Gradle 编译。

需要根据环境编程式声明时，实现 `LibraryDeclaration`：

```java
package example.plugin;

import io.github.witch.litelib.libraries.LibraryDeclaration;
import io.github.witch.litelib.libraries.LibraryPlan;

public final class MyLibraries implements LibraryDeclaration {
    @Override
    public void declare(LibraryPlan.Builder libraries) {
        libraries.library("org.apache.commons:commons-collections4:4.4");
    }
}
```

再创建 `src/main/resources/META-INF/services/io.github.witch.litelib.libraries.LibraryDeclaration`：

```text
example.plugin.MyLibraries
```

YAML 和 Java 声明可以同时使用。LiteLib 在自己的 Paper Loader 阶段，按路径顺序收集
插件目录顶层 `.jar` 的声明，并读取 Paper 的 `--add-plugin`、`--add-extra-plugin-jar`、
`--add-plugin-dir` 和 `--add-extra-plugin-dir` 参数（JDK 能提供进程参数时）。
目录外的插件还可通过 JVM 属性 `-Dlitelib.plugin-sources=路径` 明确提供来源，多个路径
用系统路径分隔符连接（Windows 为 `;`，Linux 为 `:`），路径也可以指向目录。
本项目和 WitchKit 的运行任务会自动传入来源，因此 Windows 上的 `run-paper` 同样适用。
其他插件使用 `run-paper` 时，可以按 `build.gradle.kts` 的 `PluginSourceArguments`
配置来源，或使用 `legacyPluginLoading()` 将开发 JAR 复制进插件目录。
收集完成后先校验，再解析一次共享类路径。

声明类通过临时类加载器运行，需要可访问的无参构造器。它只能依赖 JDK、Paper 和
LiteLib 的声明类型；此时插件主类、业务单例及待下载的库均未就绪。声明阶段的静态状态
不会传入业务插件。插件启用后，这份依赖计划已经固定；修改声明需要重启服务端。
这与 [Paper 的 Loader 时序](https://docs.papermc.io/paper/dev/getting-started/paper-plugins/) 一致。

AutoReg 采用 NixArena 的扫描器、过滤器、处理器设计。推荐以业务插件自己的类为锚点，
将扫描限定在该插件的 JAR 或类目录：

```java
Registration<Check> checks = AutoRegistrar.create(MyPlugin.class)
        .addPackages("example.plugin.checks")
        .filter(type -> type.isAnnotationPresent(CheckInfo.class))
        .registerToHandler(new AbstractRegisterHandler<Check>(Check.class) {
            public void register(Check check) { manager.add(check); }
            public void unregister(Check check) { manager.remove(check); }
        });
```

保留 `Registration`，在业务插件的 `onDisable` 中调用 `checks.close()`。关闭按相反顺序
执行，重复关闭不会重复注销。注册失败会对已尝试的对象调用 `unregister`，包括失败对象；
有状态的处理器应实现这个方法。清理失败会合并到异常中，其他对象仍会尝试清理。

`setScanner` 可以替换 `ClassScanner`。`create(ClassLoader)` 默认使用原版
`GuavaClassScanner`，Guava 由 Paper 提供；`create(Class<?>)` 使用仅扫描自身文件的
`PluginClassScanner`。`modifyPackages`、`filter` 和 `modifyFilters` 保留原版用法。
扫描不会运行静态初始化，处理顺序按类名固定。默认构造器允许反射访问无参构造器；
构造失败会明确抛出异常。需要依赖注入时，为 `registerToHandler` 传入第二个工厂参数。
也可通过 `discover(Target.class, factory)` 只构造对象，先校验整批内容再自行注册。

主指令可以直接继承 `AbstractMainCommand<MyPlugin>`，由基类组合 AutoReg、注解扫描和
`CommandRegistry`，自动注册当前根的子树。消费端在 `onEnable` 中调用
`new MainCommand(this).register()` 即可，完整用法见 [主指令基类](docs/main-command.md)。

```java
@CommandInfo(name = "myplugin", permission = "myplugin.use")
public final class MainCommand extends AbstractMainCommand<MyPlugin> {
    public MainCommand(MyPlugin plugin) {
        super(plugin);
    }
}
```

指令使用 `@CommandInfo` 描述节点，`parent` 引用父节点的 Java 类，默认表示根节点。
例如下面三个类分别放在各自的文件中，组成 `/bots admin spawn <count>`：

```java
@CommandInfo(name = "bots", aliases = "b", permission = "bots.use")
public final class BotsCommand extends BaseCommand { }

@CommandInfo(name = "admin", parent = BotsCommand.class, permission = "bots.admin")
public final class AdminCommand extends BaseCommand { }

@CommandInfo(name = "spawn", parent = AdminCommand.class, permission = "bots.spawn",
        description = "生成机器人", usage = "<count>")
public final class SpawnCommand extends BaseCommand {
    private final BotManager bots;

    public SpawnCommand(BotManager bots) { this.bots = bots; }

    @Override
    protected void configure(CommandAPICommand command) {
        command.withArguments(new IntegerArgument("count", 1, 10))
                .executesPlayer((player, args) -> {
                    bots.spawn(player, (Integer) args.get("count"));
                });
    }
}
```

需要显式组装节点或集中管理多个根时，也可以在 `onEnable` 中创建 `CommandRegistry`：

配置决定名称的根指令可通过 `addRoot(CommandAPICommand)` 加入同一个注册器，例如
`registry.addRoot(new CommandAPICommand("k12").withAliases("kit12")
.withPermission("example.kit").executes((sender, args) -> { loadSlot(sender, 12); }))`。
先完成 builder 的配置再调用 `register()`；注册器发布其副本，沿用原有的权限和执行器。
程序化根与注解根一起校验名称、别名和服务端命名冲突，注册失败时回滚，插件禁用或
显式 `close()` 时统一清理。程序化根本身的参数与子节点直接使用 CommandAPI 定义，
不会由注解扫描补充；已有注解树继续使用 `add`、`scan` 或 `AbstractMainCommand`。

```java
commands = new CommandRegistry(this)
        .add(new BotsCommand(), new AdminCommand(), new SpawnCommand(botManager))
        .register();
```

全是无参构造器时，可以调用 `scan(MyPlugin.class, "example.plugin.commands")`。
`scan` 也接受构造工厂。一个注册器支持多个根节点和任意深度的字面量分组，内部复用
AutoRegistrar；构造函数不会自动注册指令，也没有跨插件的全局指令单例。

名称与别名统一为小写，允许字母、数字、`_` 和 `-`。注册前会检查缺少父节点、循环、
重复类及同级名称和别名冲突。父节点的权限和 `withRequirement` 条件在后代上继续生效。
`configure` 使用原生 CommandAPI 参数、补全和玩家、控制台等执行器。
带子节点的字面量分组不接收参数；参数放在叶节点。结构、别名、权限和 usage 由注解管理，
不要在 `configure` 中注册或添加子指令。

分组自动提供 `help [page]`，每页八行，并按权限和条件隐藏不可访问的子树。
没有执行器的分组默认显示帮助；自定义执行器会保留。`help` 是分组内的保留名称。
根节点使用业务插件的命名空间，例如 `exampleplugin:bots`。

注册和关闭需要在服务端主线程进行。注册失败会回滚已尝试发布的根指令；
`commands.close()` 清理本注册器仍拥有的根、别名和对应命名空间，不会删除后续替换它们的
其他注册。业务插件被禁用时也会自动关闭。每个注册器只使用一次；需要重建时先关闭，
再创建一个新实例。

CommandAPI 11 通过 Paper 的指令生命周期发布和移除命令。推荐在 `onEnable` 注册；
运行期间注册或关闭时，实际指令树会在随后的重建中更新。LiteLib 立即停用已关闭注册器的
执行条件，通过 CommandAPI 注册记录和 Bukkit 插件身份追踪所有权，处理尚未发布的指令和
后续替换的指令。

`./gradlew test` 运行无服务端测试。`./gradlew smokeTestServer` 启动仅监听本机的临时
Paper 服务端，验证 YAML 和 Java 声明、共享类身份、AutoReg、三级指令、别名、参数与
清理，完成后自动停服。可使用 `-PpaperServerJar=/path/to/paper.jar` 指定已有服务端，
`-PsmokeExtraPluginJar=/path/to/WitchKit.jar` 一起验证消费插件。
运行数据和验证结果写入 `build/paper-smoke/`。这项验证需要网络下载测试库。
