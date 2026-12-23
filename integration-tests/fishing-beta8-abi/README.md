# beta.8 binary consumer fixture

Run with JDK 25 after building the candidate domain AAR, without recompiling the consumer between compile and runtime:

```
./gradlew -p /private/tmp/fishing-sdk-prep/abi clean classes -PoldAar=/private/tmp/astria-dec22-maven/top/cxmeow/risingstones/personal-data-domain/0.1.0-beta.8/personal-data-domain-0.1.0-beta.8.aar
./gradlew -p /private/tmp/fishing-sdk-prep/abi verifyOldConsumer -PoldAar=/private/tmp/astria-dec22-maven/top/cxmeow/risingstones/personal-data-domain/0.1.0-beta.8/personal-data-domain-0.1.0-beta.8.aar -PnewAar=/absolute/path/to/candidate-domain.aar
```

Record SHA-256 of both AARs and consumer class, verify second command reports compileJava UP-TO-DATE, and inspect runtime classpath to ensure no old domain jar is present. This checks Java-visible constructor, copy and interface call linkage only. It does not exercise Kotlin default arguments, serialization, the concrete data service, Android DEX, or end-to-end network behavior; these remain separate gates.
