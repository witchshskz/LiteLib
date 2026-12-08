# 共享 Maven 库

本页介绍向 LiteLib 的[共享类路径](concepts.md#共享类路径)添加库。
内置坐标由 [libraries.yml](../src/main/resources/META-INF/litelib/libraries.yml) 维护：
构建从这份文件导出编译依赖，Paper Loader 从同一份文件创建运行时依赖计划。
修改内置库版本只需修改此文件。

## 在插件中声明

在消费插件 JAR 内加入 `META-INF/litelib/libraries.yml`：

```yaml
libraries:
  - org.apache.commons:commons-math3:3.6.1
```

支持的顶层字段如下，均可省略：

| 字段 | 格式与作用 |
| --- | --- |
| `libraries` | Maven 坐标列表，支持 `group:artifact:version`、扩展名和 classifier |
| `repositories` | 仓库 ID 到绝对 HTTP(S) 或 file URL 的映射，`central` 为保留 ID |
| `exclusions` | `group:artifact` 列表，排除共享计划中的传递依赖 |

版本必须固定，不能使用版本区间、`LATEST`、`RELEASE` 或 `+`。相同直接声明会去重；
同一 artifact、扩展名和 classifier 的直接版本冲突、仓库 ID 对应不同 URL、重复 YAML
键、未知字段或错误类型都会阻止加载，并报告声明来源。传递依赖按 Maven 规则解析。

管理员也可创建 `plugins/LiteLib/libraries.yml`，格式相同。仓库和排除规则对整个计划生效；
内置排除项复用 Paper 提供的 SLF4J 与 Gson。Paper 缓存下载的库到服务端 `libraries/`。

## 使用 Java 声明

实现 [LibraryDeclaration](reference.md#librarydeclaration)，通过
[LibraryPlan.Builder](reference.md#builder) 添加坐标、仓库或排除项。
完整示例见 [ExtraLibraries.java](../src/docs/java/example/plugin/ExtraLibraries.java)。

在 `META-INF/services/io.github.witch.litelib.libraries.LibraryDeclaration` 写入实现类名：

```text
example.plugin.ExtraLibraries
```

YAML 与 Java 声明可同时使用。声明器需要可访问的公共无参构造器，并遵守
[Loader 阶段的限制](concepts.md#共享类路径)。声明器的静态状态不会传入业务插件。

## 发现插件来源

[LibraryRequests](reference.md#libraryrequests) 按路径顺序收集插件目录顶层的 `.jar`，
并在 JDK 提供进程参数时读取 Paper 的 `--add-plugin`、`--add-extra-plugin-jar`、
`--add-plugin-dir` 和 `--add-extra-plugin-dir`。

开发 JAR 不在插件目录内时，可用 JVM 属性 `litelib.plugin-sources` 指定额外的 JAR
或目录。多个路径使用系统分隔符：Windows 为 `;`，Linux 为 `:`。

```shell
java -Dlitelib.plugin-sources=/path/to/ExamplePlugin.jar -jar paper.jar --nogui
```

LiteLib 和 WitchKit 的 Gradle 运行任务已传入此属性。其他项目使用 run-paper 时，可参考
[构建脚本中的 PluginSourceArguments](../build.gradle.kts)，或将开发 JAR 复制到插件目录。
