# Saved data is JSON (kotlinx.serialization). Keep the data model intact so
# field names in the saved file never change between builds.
-keep class app.hourglass.data.** { *; }
-keepattributes *Annotation*, InnerClasses, Signature
