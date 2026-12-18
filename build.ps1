$ErrorActionPreference='Stop'
$PSNativeCommandUseErrorActionPreference=$true
Set-Location $PSScriptRoot
$sdk="$env:LOCALAPPDATA/Android/Sdk"
$env:Path="$sdk/build-tools/37.0.0;$env:Path"
$env:JAVA_HOME=(Get-Item (Get-Command java).Source).Directory.Parent.FullName
$android="$sdk/platforms/android-37.0/android.jar"
$cache="$HOME/.gradle/caches/modules-2/files-2.1/io.github.libxposed"
foreach($lib in 'api','service','interface'){
    $dest="build/$lib"
    New-Item -ItemType Directory -Force $dest | Out-Null
    $aar=Get-ChildItem "$cache/$lib/102.0.0/*/$lib-102.0.0.aar" -ErrorAction SilentlyContinue | Select-Object -First 1
    if($aar){$file=$aar.FullName}else{
        $file="$pwd/$dest/$lib.aar"
        Invoke-WebRequest "https://repo.maven.apache.org/maven2/io/github/libxposed/$lib/102.0.0/$lib-102.0.0.aar" -OutFile $file
    }
    $archive=[IO.Compression.ZipFile]::OpenRead($file)
    try{[IO.Compression.ZipFileExtensions]::ExtractToFile($archive.GetEntry("classes.jar"),"$pwd/$dest/classes.jar",$true)}finally{$archive.Dispose()}
}
$stage="build/$([guid]::NewGuid().ToString('N'))"
$classes="$stage/classes"
New-Item -ItemType Directory -Force $classes,dex | Out-Null
Copy-Item -Recurse res "$stage/res"
& "$PSScriptRoot/icons.ps1" -Dir "$stage/res/drawable"
aapt2 compile --dir "$stage/res" -o resources.zip
aapt2 link -I "$android" --manifest AndroidManifest.xml --no-resource-deduping --no-auto-version --java "$stage/gen" -o shell.apk resources.zip
javac -encoding UTF-8 --release 17 -cp "build/api/classes.jar;build/service/classes.jar;build/interface/classes.jar;$android" -d $classes Main.java PlainMobile.java Match.java Panel.java KeyMark.java NetworkWatch.java Details.java Screen.java Releases.java Protocol.java Survey.java Battery.java ChargeMark.java StatusStyle.java "$stage/gen/cn/aiexile/iossignal/R.java"
jar cf code.jar -C $classes .
d8.bat --min-api 33 --lib $android --classpath build/api/classes.jar --output dex code.jar build/service/classes.jar build/interface/classes.jar
$zip=[IO.Compression.ZipFile]::Open("$pwd/shell.apk",[IO.Compression.ZipArchiveMode]::Update)
try{
 foreach($f in Get-ChildItem META-INF/xposed -File){[void][IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip,$f.FullName,"META-INF/xposed/$($f.Name)")}
 [void][IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip,"$pwd/dex/classes.dex","classes.dex")
}finally{$zip.Dispose()}
zipalign -f 4 shell.apk aligned.apk
if(!$env:IOS_SIGNAL_KEYSTORE){
    Write-Host "Unsigned APK: $pwd/aligned.apk"
    return
}
$version=([xml](Get-Content AndroidManifest.xml -Raw)).manifest.versionName
$out="build/iOS-27-StatusBar-$version.apk"
$passArgs=@()
if($env:IOS_SIGNAL_PASSWORD_FILE){$passArgs=@('--ks-pass',"file:$env:IOS_SIGNAL_PASSWORD_FILE")}
apksigner.bat sign --ks $env:IOS_SIGNAL_KEYSTORE @passArgs --v4-signing-enabled false --out $out aligned.apk
apksigner.bat verify --verbose $out
zipalign -c 4 $out
