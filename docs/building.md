# 构建与发布

## 本地构建

使用 Java 21 和仓库内的 Gradle Wrapper。Windows 将 `./gradlew` 换成 `gradlew.bat`。

```shell
./gradlew build
python .github/scripts/check_docs.py
```

`build` 运行单元测试、编译文档示例并生成主插件、sources 和 Javadoc JAR。
制品名称来自 `gradle.properties` 的 `version`，例如 `LiteLib-1.0.1.jar`。
[快速接入](quick-start.md) 说明服务端需要安装哪些插件。

## CI 与版本

`gradle.properties` 是版本号的维护入口。格式为 `X.Y.Z` 或 `X.Y.Z-suffix`。
推送分支、拉取请求、数字开头的标签和手动运行都会执行 CI，测试通过后上传
`LiteLib-<version>` 构建产物。标签必须与属性文件完全相同，例如 `1.0.1`；不加 `v`。
版本不匹配时，CI 在版本校验步骤失败，不进入构建或发布。

默认分支构建成功后，CI 会为尚未发布的版本自动创建同名标签和 GitHub Release，
上传主插件、sources、Javadoc 及 `SHA256SUMS`。数字标签的构建也可以发布。
带后缀的版本标记为预发布；`-SNAPSHOT` 版本只构建。拉取请求和其他分支只构建。
发布使用 GitHub 提供的 `GITHUB_TOKEN`，只有发布任务申请 `contents: write`。

后续提交沿用已发布的版本号时，CI 保留原有发布。要发布新内容，先提高属性文件的版本号。
已有标签指向其他提交且尚无 Release 时，发布失败，避免把当前构建挂到错误的标签上。
同一提交重跑时可继续上传草稿的资源；已经公开的 Release 会直接保留。

## JitPack

[jitpack.yml](../jitpack.yml) 指定 Java 21，并通过 Gradle 的 Maven Publish 任务生成制品。
JitPack 将请求的标签作为 Maven 版本，坐标为 `com.github.witchshskz:LiteLib:<tag>`。
发布机制见 [JitPack 构建文档](https://docs.jitpack.io/building/)。

首次切换时先将 LiteLib 的发布配置合入默认分支，让 CI 生成 `1.0.1` Release 和标签；
再请求或消费 JitPack 的 `1.0.1` 制品。JitPack 在第一次解析该坐标时构建，
可在 [LiteLib 的 JitPack 页面](https://jitpack.io/#witchshskz/LiteLib) 查看状态。
确认成功后，再构建依赖该版本的 WitchKit。后续升级修改 WitchKit 的
`gradle.properties` 中的 `liteLibVersion`。

消费端不需要相邻的源码仓库、Gradle 组合构建或 Maven Local 制品。

## Paper 集成验证

```shell
./gradlew smokeTestServer
```

任务在临时 Paper 服务端中验证共享类身份、YAML/Java 声明、自动注册和指令生命周期，
完成后自动停服。结果与日志位于 `build/paper-smoke/`。它需要下载服务端及测试库，
不属于默认的无服务端单元测试。

可用 `-PpaperServerJar=/path/to/paper.jar` 指定已有服务端，
用 `-PsmokeExtraPluginJar=/path/to/consumer.jar` 一起加载消费插件。
