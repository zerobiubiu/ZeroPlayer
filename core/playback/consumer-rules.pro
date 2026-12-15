# libplayer.so 通过 JNI 反向调用 MPVLib 的回调与属性方法，R8 不可重命名或裁剪。
-keep class dev.jdtech.mpv.MPVLib { *; }
-keep class dev.jdtech.mpv.MPVLib$* { *; }
