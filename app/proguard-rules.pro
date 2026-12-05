# NewPipe Extractor (GPL-3.0-or-later) runs Rhino scripts and resolves its own
# classes by name, so renaming them breaks stream extraction.
-keep class org.schabi.newpipe.** { *; }
-keep class org.mozilla.javascript.** { *; }
-dontwarn org.mozilla.javascript.**
-dontwarn javax.script.**
-dontwarn org.jsoup.**
