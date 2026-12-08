# 自动注册

本页介绍如何发现业务插件中的类，并把对象注册到已有的 Bukkit 或业务入口。
先了解[注册所有权](concepts.md#注册所有权)。

## 限定扫描范围

用业务插件自己的类作为 [AutoRegistrar](reference.md#autoregistrar) 的锚点，再添加待扫描
的包。锚点模式使用 [PluginClassScanner](reference.md#pluginclassscanner)，扫描范围限制在
锚点所在的 JAR 或 classes 目录。扫描不会执行类的静态初始化，候选项按类名排序。

[ListenerRegistration.java](../src/docs/java/example/plugin/ListenerRegistration.java)
给出了完整的 Bukkit 监听器注册示例。它使用
[AbstractRegisterHandler](reference.md#abstractregisterhandler) 指定目标类型，在注册时调用
Bukkit 事件注册，在注销时调用 `HandlerList.unregisterAll`。将无参监听器放入示例指定的
`example.plugin.listeners` 包即可。

保留返回的 [Registration](reference.md#registration)，在插件 `onDisable` 中关闭。
处理器需要能撤销一次部分失败的注册；关闭时的异常会合并，其他对象仍会尝试清理。

## 过滤与构造

[AutoRegistrar](reference.md#autoregistrar) 的 `filter` 追加条件，`modifyFilters`
修改条件列表；`modifyPackages` 修改扫描包。默认构造器通过反射访问无参构造器，跳过
接口、抽象类和不匹配的类型。非静态内部类会报错。

需要注入依赖时，向 `registerToHandler` 的第二个参数提供工厂；只需构造而暂不注册时，
使用 `discover` 的工厂重载。工厂必须返回扫描类型的非空实例。构造函数只初始化对象，
把可撤销的副作用放进处理器，才能在整批注册失败时清理。

## 自定义扫描器

实现 [ClassScanner](reference.md#classscanner)，通过
[AutoRegistrar](reference.md#autoregistrar) 的 `setScanner` 替换默认策略。
直接传入 `ClassLoader` 时默认使用 [GuavaClassScanner](reference.md#guavaclassscanner)，
其范围取决于类加载器可见内容。共享基础插件的调用者通常应优先使用自己的类作为锚点。
