# The widgets update through WorkManager, and the one Glance brings (2.7.1) keeps the classes it
# makes by name but not their constructors, which R8 then removes. Room makes WorkManager's
# database the same way.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class * extends androidx.work.InputMerger { <init>(); }

# Glance finds a widget's placed copies by its class name. R8 merges the two widget classes into
# one, so updating either redraws both kinds, and the bars turn into the calendar.
-keep class * extends androidx.glance.appwidget.GlanceAppWidget
