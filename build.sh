set -e
B=$(ls -d $ANDROID_HOME/build-tools/* | sort -V | tail -1)
J=$(ls -d $ANDROID_HOME/platforms/android-* | sort -V | tail -1)/android.jar
mkdir -p out/c out/lib/arm64-v8a
javac --release 11 -cp $J -d out/c Main.java
$B/d8 --lib $J --output out out/c/com/turnip/switcher/*.class
$B/aapt2 link -I $J --manifest AndroidManifest.xml -o out/a.apk
echo x > out/lib/arm64-v8a/libplaceholder.so
(cd out && zip -q a.apk classes.dex lib/arm64-v8a/libplaceholder.so)
$B/zipalign -f 4 out/a.apk out/b.apk
keytool -genkeypair -keystore out/k -storepass android -keypass android -alias k -keyalg RSA -validity 10000 -dname CN=a
$B/apksigner sign --ks out/k --ks-pass pass:android --out TurnipSwitcher.apk out/b.apk
