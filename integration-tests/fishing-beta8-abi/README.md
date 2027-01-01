# beta.8 二进制兼容夹具

用 JDK 25 运行。先构建候选的 domain AAR，编译与运行两步之间不要重新编译消费者：

```
./gradlew -p /private/tmp/fishing-sdk-prep/abi clean classes -PoldAar=/private/tmp/astria-dec22-maven/top/cxmeow/risingstones/personal-data-domain/0.1.0-beta.8/personal-data-domain-0.1.0-beta.8.aar
./gradlew -p /private/tmp/fishing-sdk-prep/abi verifyOldConsumer -PoldAar=/private/tmp/astria-dec22-maven/top/cxmeow/risingstones/personal-data-domain/0.1.0-beta.8/personal-data-domain-0.1.0-beta.8.aar -PnewAar=/absolute/path/to/candidate-domain.aar
```

记录两个 AAR 与消费者类的 SHA-256，确认第二条命令报告 `compileJava UP-TO-DATE`，并检查运行类路径里
没有旧的 domain jar。本夹具只检查 Java 可见的构造函数、`copy` 和接口调用链接，不覆盖 Kotlin 默认参数、
序列化、具体数据服务、Android DEX 和端到端网络行为，这些仍是单独的门禁。
