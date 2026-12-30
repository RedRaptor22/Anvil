# Nothing in either module is reached by reflection: documents are written and
# read by hand (core/Json.kt), and the one thing looked up by name is an icon,
# which res/raw/keep.xml looks after. So R8 is given a free hand with all of it,
# and the vector maths under every stroke is what gains most.

# A crash report has to say where. The names come back through mapping.txt,
# which the app bundle carries to Play; keep a copy of it for each release.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
