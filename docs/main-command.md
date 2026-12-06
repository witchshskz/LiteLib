# 主指令基类

`AbstractMainCommand<P>` 是一个可直接继承的主指令。它本身也是 `BaseCommand`，内部组合
AutoReg 和 `CommandRegistry`，处理包扫描、根归属过滤、实例创建、树校验和注册。
消费端只需声明根的注解、传入插件实例，然后调用 `register()`。

```java
package example.plugin.command;

import example.plugin.MyPlugin;
import io.github.witch.litelib.command.AbstractMainCommand;
import io.github.witch.litelib.command.CommandInfo;

@CommandInfo(name = "example", aliases = "ex", permission = "example.use")
public final class MainCommand extends AbstractMainCommand<MyPlugin> {
    public MainCommand(MyPlugin plugin) {
        super(plugin);
    }
}
```

子指令继续继承 `BaseCommand`，通过 `parent` 指向主指令或中间分组。下面的类放在
`example.plugin.command` 或其子包中，会注册为 `/example hello`：

```java
package example.plugin.command.impl;

import dev.jorel.commandapi.CommandAPICommand;
import example.plugin.command.MainCommand;
import io.github.witch.litelib.command.BaseCommand;
import io.github.witch.litelib.command.CommandInfo;

@CommandInfo(name = "hello", parent = MainCommand.class, description = "发送问候")
public final class HelloCommand extends BaseCommand {
    @Override
    protected void configure(CommandAPICommand command) {
        command.executes((sender, args) -> {
            sender.sendMessage("你好");
        });
    }
}
```

在插件的 `onEnable` 中调用：

```java
new MainCommand(this).register();
```

默认扫描具体主指令类所在的包及其子包，扫描范围限制在该类的 JAR 或 classes 目录。
基类会沿每个候选类的 `@CommandInfo.parent` 链检查归属，只实例化当前主指令的后代。
自身根实例由调用者提供，不会再次构造；同一个包里的其他根和其他根的子树不会被实例化。
这允许多个主指令共用一个包，而不需要消费端重复编写排除主类和筛选子树的代码。

需要不同扫描范围时，通过构造器明确指定一个或多个包：

```java
public MainCommand(MyPlugin plugin) {
    super(plugin, "example.plugin.admincommands", "example.plugin.playercommands");
}
```

中间分组同样使用 `@CommandInfo(parent = ...)`，每一级被引用的父节点都要包含在扫描范围
内。根类必须自己声明 `@CommandInfo`，并保持默认的根 `parent`；子节点的 `parent` 应指向
具体的主指令类。最终树的权限、别名、帮助、缺少父节点及冲突校验由 `CommandRegistry`
处理。没有子指令时，根需要在 `configure` 中定义自己的执行器，否则注册会报错。

需要给某个子指令注入业务对象时，覆盖创建方法即可。`plugin()` 按泛型返回业务插件，
主指令不需要再保存一份插件字段：

```java
@Override
protected BaseCommand createCommand(Class<? extends BaseCommand> type) {
    if (type == SpawnCommand.class) {
        return new SpawnCommand(plugin().getBotManager());
    }
    return super.createCommand(type);
}
```

默认创建方法使用 AutoReg 的可访问无参构造器。工厂必须返回所扫描的具体类型，不能用
带有另一套注解的子类替换它，否则注册会明确报错。主指令和
子指令的构造函数应只接收依赖和初始化字段，避免在构造中注册事件或启动任务。
主指令构造器不会触发扫描、工厂或可覆盖方法，业务字段在 `register()` 调用前已完成初始化。

需要增加发现条件或替换 `ClassScanner` 时，覆盖 `configureDiscovery`：

```java
@Override
protected void configureDiscovery(AutoRegistrar registrar) {
    registrar.filter(type -> type != ExperimentalCommand.class);
}
```

基类在这个方法返回后追加根归属过滤，消费端修改 AutoReg 过滤器时不会意外把其他根纳入
当前注册。自定义过滤器需要保留所选子指令的中间父节点，否则树校验会明确报错。
默认 `configure` 仍可用于主指令自身的参数或执行器；已有子节点的字面量分组不接受参数。

注册和关闭都在服务端主线程执行。成功注册后再次调用 `register()` 会报错；显式 `close()`
可以重复调用，但关闭后的实例不能再次注册。发现、构造或发布失败时，基类会清理本次
注册并保留原始异常；未关闭的失败实例可以在问题修正后重新尝试。

扫描、工厂和指令配置回调中不能递归注册或关闭同一个主指令。插件禁用时，内部注册器会
自动移除其拥有的根、别名和命名空间；需要提前移除时可保留主指令实例并调用 `close()`。
命令的实际发布和移除仍遵循 CommandAPI 11 的 Paper 指令重建时序。
