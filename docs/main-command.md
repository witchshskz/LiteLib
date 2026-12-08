# 主指令与指令树

本页介绍注解指令树和按根发现子指令。先完成[快速接入](quick-start.md)，并了解
[注册所有权](concepts.md#注册所有权)。

## 声明主指令

主指令继承 [AbstractMainCommand](reference.md#abstractmaincommand)，通过
[CommandInfo](reference.md#commandinfo) 声明名称、别名和权限。
完整示例见 [MainCommand.java](../src/docs/java/example/plugin/command/MainCommand.java)。

泛型参数是业务插件类型。构造器把插件实例传给基类，在插件的 `onEnable` 中创建实例并
调用 `register()`。构造器只保存依赖，扫描和注册在显式调用时执行。

默认扫描主指令所在包及子包，范围限制在主指令类的 JAR 或 classes 目录。扫描沿
注解的 `parent` 链筛选后代，其他根及其子树不会被实例化。需要多个扫描包时，
在构造器的插件参数之后传入包名。所有中间父节点都必须包含在扫描范围内。

## 声明子指令与参数

子指令继承 [BaseCommand](reference.md#basecommand)，注解的 `parent` 指向根或中间节点。
[HelloCommand.java](../src/docs/java/example/plugin/command/HelloCommand.java)
声明了 `/tools hello <count>`，使用 CommandAPI 的整数参数限定数量为 1 至 10。

参数、补全、玩家和控制台执行器在 `configure` 中使用原生 CommandAPI API 配置。
名称、别名、权限、usage 和父子关系由注解管理；不要在此回调中注册指令或追加子节点。
有子节点的字面量分组不接受参数，参数应放在叶节点。

## 构造与发现扩展

[AbstractMainCommand](reference.md#abstractmaincommand) 的 `plugin()` 返回带泛型的业务插件。
默认工厂访问无参构造器；需要依赖注入时，覆盖 `createCommand`，为指定的具体类提供实例，
其余类委托给基类。工厂必须返回所扫描的具体类型，不能用另一种注解类型替代。

覆盖 `configureDiscovery` 可给 [AutoRegistrar](reference.md#autoregistrar) 增加过滤器或
替换扫描器。基类在回调结束后追加根归属过滤；自定义过滤不能遗漏被保留子节点的父节点。

## 显式组装和动态名称

多个独立根可以由 [CommandRegistry](reference.md#commandregistry) 统一管理：
`add` 接收已构造的注解节点，`scan` 使用插件锚点发现节点，也支持构造工厂。
`addRoot` 接收已经配置好的 `CommandAPICommand`，适合由配置决定名称的根。
[快速接入中的插件](../src/docs/java/example/plugin/ExamplePlugin.java) 使用了这种形式。

程序化根与注解根共用冲突检查、回滚和清理。注册器发布 builder 的副本，保留执行器、
参数、权限和条件；程序化根的子节点由 CommandAPI 定义，注解扫描不会向其中补充节点。

## 树规则与帮助

[CommandRegistry](reference.md#commandregistry) 在发布前检查缺失父节点、循环、重复类、
同级名称与别名冲突，以及服务端已有命令的冲突。名称和别名统一为小写，
允许字母、数字、下划线和连字符。父节点的权限和 `withRequirement` 条件对后代继续生效。

分组自动提供 `help [page]`，每页八行，按权限和条件隐藏无法访问的子树。
没有执行器的分组默认显示帮助；自定义执行器会保留。`help` 是分组保留名称。
既没有子节点又没有执行器的节点无法注册。命名空间来自业务插件的名称。

## 生命周期

注册和关闭必须在服务端主线程执行，通常在 `onEnable` 和 `onDisable` 中调用。
注册失败会回滚已尝试发布的根；关闭仅清理仍由自己拥有的根和别名。
CommandAPI 11 在后续 Paper 指令重建时实际发布或移除命令，关闭会立即停用执行条件。

[CommandRegistry](reference.md#commandregistry) 只使用一次，重建时创建新实例。
[AbstractMainCommand](reference.md#abstractmaincommand) 成功注册后不能重复注册，关闭可以
重复调用；尚未关闭的失败实例可以在修正问题后重试。扫描、工厂和配置回调不能递归注册
或关闭同一个主指令。所属插件禁用时会自动清理其注册器。
