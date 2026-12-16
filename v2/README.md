# Bestie 2.0 (v2)

A DM-only Instagram client for Android. It opens straight into Instagram DMs, hides the
feed, explore and the reels feed, and makes a reel opened from a chat a dead end: you can
watch the one reel a friend sent, but you cannot swipe on to any other reel.

Version 2.2.2, package `com.sanidhya.bestie`, versionCode 15, minSdk 24, targetSdk 34.

## How it works

- `MainActivity` is a WebView on `instagram.com/direct/inbox/` with our own four-icon
  bottom bar (chat, activity, profile, app lock). Instagram's own nav, explore and reels
  links are hidden.
- `UrlPolicy` blocks the home feed, `/explore/` and the `/reels/` feed; anything blocked
  is bounced back to the DM inbox. Non-Instagram links open in the normal browser.
- `assets/bestie.js` is injected on every page. It applies the dark shell, hides
  Instagram's chrome, and runs the reel lock:
  - a reel viewer is either a `/reel/<id>/` or `/reels/<id>/` route, or any video that
    fills more than about 30% of the screen (which is how a reel opened from a chat shows
    up as a modal over the DM screen);
  - in a viewer every scroll container gets `overflow: hidden`, scroll snapping off and
    `touch-action: none`; the preloaded next reels are hidden and paused; the playing
    video's loop is turned off; touch swipes, wheel and arrow keys are blocked;
  - when the reel ends, an end card says "That is the end of this reel." with a
    "Back to chat" button.
  - comment sheets still scroll, so reading comments is not blocked.

## Building the APK

There is no Gradle here on purpose: the app is plain Java plus resources and builds with
the Android SDK build tools directly.

    # needs: JDK 17, Android SDK build-tools 35, platform android-35
    SDK=/path/to/build-tools/35.0.0
    JAR=/path/to/platforms/android-35/android.jar
    aapt2 compile --dir res -o res.zip
    aapt2 link -o unsigned.apk -I $JAR --manifest AndroidManifest.xml -R res.zip --java gen --auto-add-overlay
    javac -source 8 -target 8 -classpath $JAR -d classes $(find gen java -name '*.java')
    d8 --lib $JAR --min-api 24 --output dexout $(find classes -name '*.class')
    zip -X unsigned.apk classes.dex assets/bestie.js
    zipalign -f -p 4 unsigned.apk aligned.apk
    apksigner sign --ks bestie.jks --out bestie.apk aligned.apk

`build.sh` does exactly this end to end.
