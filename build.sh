set -e
sudo apt-get install -y imagemagick
PAD_MB=60   # filler so the APK is ~60-70 MB. Set 0 for a small APK.
npm install
npx cap add android
P=android/app/src/main; R=$P/res; J=$P/java/com/ttnagi/vrlink
cp native/LinkPlugin.java $J/
cat > $J/MainActivity.java <<'E'
package com.ttnagi.vrlink;
import android.os.Bundle;
import com.getcapacitor.BridgeActivity;
public class MainActivity extends BridgeActivity {
  @Override public void onCreate(Bundle b){registerPlugin(LinkPlugin.class);super.onCreate(b);getWindow().addFlags(128);}
  @Override public void onWindowFocusChanged(boolean f){super.onWindowFocusChanged(f);if(f)getWindow().getDecorView().setSystemUiVisibility(5894);}
}
E
PERM=""
for p in ACCESS_NETWORK_STATE ACCESS_WIFI_STATE BLUETOOTH BLUETOOTH_ADMIN BLUETOOTH_CONNECT BLUETOOTH_ADVERTISE BLUETOOTH_SCAN; do
  PERM="$PERM<uses-permission android:name=\"android.permission.$p\"/>"
done
sed -i "s#<application#$PERM<application#" $P/AndroidManifest.xml
sed -i 's#<activity#<activity android:screenOrientation="sensorLandscape"#' $P/AndroidManifest.xml
rm -rf $R/mipmap-anydpi-v26
for s in mdpi:48 hdpi:72 xhdpi:96 xxhdpi:144 xxxhdpi:192; do
  for n in ic_launcher ic_launcher_round ic_launcher_foreground; do
    convert www/me.jpg -resize ${s#*:}x${s#*:} $R/mipmap-${s%:*}/$n.png
  done
done
if [ "$PAD_MB" -gt 0 ]; then mkdir -p $P/assets; head -c ${PAD_MB}M /dev/urandom > $P/assets/pad.bin; fi
npx cap sync android
cd android && chmod +x gradlew && ./gradlew assembleDebug --no-daemon
