# 快速接入

完成后，玩家可以执行 `/example` 收到一条消息。开发与运行均使用 Java 21；
服务端使用 Paper 1.21.11，并安装 CommandAPI 11.2.0 的 Paper 插件版。

## 添加编译依赖

在业务插件的 `build.gradle.kts` 中加入 JitPack，只让 LiteLib 从这里解析：

```kotlin
repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    exclusiveContent {
        forRepository { maven("https://jitpack.io") }
        filter { includeModule("com.github.witchshskz", "LiteLib") }
    }
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT")
    compileOnly("com.github.witchshskz:LiteLib:1.0.2")
    compileOnly("dev.jorel:commandapi-paper-core:11.2.0")
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(21)
}
```

LiteLib 的 POM 和 Gradle 元数据会导出其内置共享库的编译依赖。
自行添加的库仍需在消费插件中声明编译依赖，见 [共享 Maven 库](libraries.md)。
版本选择与首次发布顺序见 [构建与发布](building.md)。

## 声明插件依赖

业务插件的 `src/main/resources/paper-plugin.yml`：

```yaml
name: ExamplePlugin
version: '1.0.0'
main: example.plugin.ExamplePlugin
api-version: '1.21.11'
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

依赖条目同时规定加载顺序与[共享类路径](concepts.md#共享类路径)。
直接使用 CommandAPI 类型时，也要显式声明 CommandAPI。

## 注册一个根指令

下面是完整的 [ExamplePlugin.java](../src/docs/java/example/plugin/ExamplePlugin.java)。
它使用 [CommandRegistry](reference.md#commandregistry) 管理[注册所有权](concepts.md#注册所有权)。

<!-- example: src/docs/java/example/plugin/ExamplePlugin.java -->
```java
package example.plugin;

import dev.jorel.commandapi.CommandAPICommand;
import io.github.witch.litelib.command.CommandRegistry;
import org.bukkit.plugin.java.JavaPlugin;

public final class ExamplePlugin extends JavaPlugin {
    private CommandRegistry commands;

    @Override
    public void onEnable() {
        commands = new CommandRegistry(this)
                .addRoot(new CommandAPICommand("example")
                        .executesPlayer((player, args) -> {
                            player.sendMessage("Hello from LiteLib");
                        }))
                .register();
    }

    @Override
    public void onDisable() {
        if (commands != null) commands.close();
    }
}
```

## 安装并验证

构建业务插件，将其 JAR、[LiteLib 发布包](https://github.com/witchshskz/LiteLib/releases)
中的主插件 JAR，以及 CommandAPI Paper 插件放进服务端 `plugins/` 目录。启动服务器，
以玩家身份执行 `/example`。LiteLib 的 sources 和 Javadoc JAR 用于开发，无需安装。

注解式主指令见 [主指令与指令树](main-command.md)；其他 API 见 [文档目录](README.md)。
