# LiteLib

LiteLib 是面向 Paper 插件的基础库插件，提供共享 Maven 库、自动注册、注解指令树和
多文件 YAML 配置管理。开发与运行需要 Java 21、Paper 1.21.11 和 CommandAPI 11.2.0 Paper 版。

- [快速接入](docs/quick-start.md)
- [模块文档与 API](docs/README.md)
- [构建、CI 与自动发布](docs/building.md)
- [发布包](https://github.com/witchshskz/LiteLib/releases) · [JitPack](https://jitpack.io/#witchshskz/LiteLib)

编译依赖使用 JitPack 坐标 `com.github.witchshskz:LiteLib:1.0.1`；
运行时将 LiteLib 与 CommandAPI 安装到服务端的 `plugins/` 目录。

本地构建使用仓库内的 Gradle Wrapper：

```shell
./gradlew build
```

LiteLib 使用 [MIT 许可证](LICENSE)，来源归属见 [NOTICE](NOTICE)。
