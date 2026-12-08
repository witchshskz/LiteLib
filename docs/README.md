# LiteLib 文档

LiteLib 是 Paper 插件共用的基础插件。业务插件可以复用同一份 Maven 库类路径，
按类型发现并注册对象，声明指令树，以及管理自己的 YAML 配置。

先阅读 [快速接入](quick-start.md)，再按需要选择模块：

| 文档 | 适用任务 |
| --- | --- |
| [运行方式](concepts.md) | 理解共享类路径、注册所有权和配置快照 |
| [共享 Maven 库](libraries.md) | 添加运行时库，配置声明来源 |
| [自动注册](autoreg.md) | 扫描插件内的类，注入依赖并管理清理 |
| [主指令与指令树](main-command.md) | 声明根、子指令、参数和帮助 |
| [配置管理](configuration.md) | 加载、校验、保存及重载 YAML |
| [API 参考](reference.md) | 查找公开类型及扩展接口 |
| [构建与发布](building.md) | 运行验证，通过版本号发布和接入 JitPack |

示例使用通用的 `example.plugin` 包。[示例源码](../src/docs/java/example/plugin)
会随 `./gradlew build` 编译，但不会进入发布的插件 JAR。
