$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
$env:JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"
$env:Path="$env:JAVA_HOME\bin;$env:Path"
$sdk="$env:LOCALAPPDATA\Android\Sdk"
$b="$sdk\build-tools\36.1.0"
$j="$sdk\platforms\android-34\android.jar"
function CheckExit {if($LASTEXITCODE){throw "Build failed"}}
New-Item -Force -ItemType Directory ../build/classes | Out-Null
$files=(Get-ChildItem -Recurse -Filter *.java).FullName
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$j;$b\core-lambda-stubs.jar" -d ../build/classes $files
CheckExit
Set-Location ../build
jar cf app.jar -C classes .
CheckExit
& "$b\d8.bat" --min-api 29 --lib $j app.jar
CheckExit
& "$b\aapt.exe" package -f -M ../src/AndroidManifest.xml -I $j -F base.apk
CheckExit
& "$b\aapt.exe" add base.apk classes.dex
CheckExit
& "$b\zipalign.exe" -f 4 base.apk aligned.apk
CheckExit
if(!(Test-Path test.jks)){keytool -genkeypair -keystore test.jks -alias test -keyalg RSA -validity 3650 -storepass android -keypass android -dname "CN=Local Test"; CheckExit}
& "$b\apksigner.bat" sign --ks test.jks --ks-pass pass:android --out QuestRelay.apk aligned.apk
CheckExit
& "$b\apksigner.bat" verify --verbose QuestRelay.apk
CheckExit
