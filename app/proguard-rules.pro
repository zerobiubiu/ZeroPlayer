# Room / Hilt / Compose / Media3 的基础规则由各依赖的 consumer rules 提供。
# 额外显式保留 Room 生成实现、libmpv JNI 桥接与本地诊断所需行号信息。
-keep class com.privateplayer.core.database.**_Impl { *; }
-keep class dev.jdtech.mpv.MPVLib { *; }
-keep class dev.jdtech.mpv.MPVLib$* { *; }
-keepattributes SourceFile,LineNumberTable
