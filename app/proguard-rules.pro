# ML Kit (barcode scanner) creates its registrars by reflection. The library's own rule keeps the class but not
# the constructor under R8 full mode, and the release app then crashes on scan.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
