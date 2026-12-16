set -e
export JAVA_HOME=/tmp/jdk-17.0.21.1+2
export PATH=$JAVA_HOME/bin:$PATH
SDK=/tmp/sdk/android-15
JAR=/tmp/sdk/android-35/android.jar
AAPT2=$SDK/aapt2
APP=/tmp/app
rm -rf $APP/gen $APP/classes $APP/dexout $APP/apkroot $APP/unsigned.apk $APP/aligned.apk $APP/res.zip $APP/bestie-2.1.0.apk
mkdir -p $APP/gen $APP/classes $APP/dexout $APP/apkroot/assets

$AAPT2 compile --dir $APP/res -o $APP/res.zip
$AAPT2 link -o $APP/unsigned.apk -I $JAR --manifest $APP/AndroidManifest.xml \
    -R $APP/res.zip --java $APP/gen --auto-add-overlay

javac -source 8 -target 8 -nowarn -classpath $JAR \
    -d $APP/classes $(find $APP/gen $APP/java -name '*.java')

$SDK/d8 --lib $JAR --min-api 24 --output $APP/dexout $(find $APP/classes -name '*.class')

cp $APP/assets/bestie.js $APP/apkroot/assets/bestie.js
cp $APP/dexout/classes.dex $APP/apkroot/classes.dex
( cd $APP/apkroot && zip -q -X $APP/unsigned.apk classes.dex assets/bestie.js )

$SDK/zipalign -f -p 4 $APP/unsigned.apk $APP/aligned.apk

if [ ! -f $APP/bestie.jks ]; then
  keytool -genkeypair -keystore $APP/bestie.jks -alias bestie -keyalg RSA -keysize 2048 \
    -validity 10950 -storepass bestie2026 -keypass bestie2026 \
    -dname "CN=Bestie, O=Sanidhya Sangle, C=IN" >/dev/null 2>&1
fi

$SDK/apksigner sign --ks $APP/bestie.jks --ks-pass pass:bestie2026 --key-pass pass:bestie2026 \
    --v1-signing-enabled true --v2-signing-enabled true \
    --out $APP/bestie-2.1.0.apk $APP/aligned.apk
echo BUILD_OK
