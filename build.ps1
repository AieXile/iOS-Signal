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
$classes="build/classes-$([guid]::NewGuid().ToString('N'))"
New-Item -ItemType Directory -Force $classes,dex | Out-Null
javac -encoding UTF-8 --release 17 -cp "build/api/classes.jar;build/service/classes.jar;build/interface/classes.jar;$android" -d $classes Main.java Match.java Panel.java KeyMark.java NetworkWatch.java Details.java Screen.java Protocol.java Survey.java Battery.java ChargeMark.java
jar cf code.jar -C $classes .
d8.bat --min-api 33 --lib $android --classpath build/api/classes.jar --output dex code.jar build/service/classes.jar build/interface/classes.jar
aapt2 compile --dir res -o resources.zip
aapt2 link -I "$android" --manifest AndroidManifest.xml -o shell.apk resources.zip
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
$out="build/iOS-Signal-3.5.apk"
$passArgs=@()
if($env:IOS_SIGNAL_PASSWORD_FILE){$passArgs=@('--ks-pass',"file:$env:IOS_SIGNAL_PASSWORD_FILE")}
apksigner.bat sign --ks $env:IOS_SIGNAL_KEYSTORE @passArgs --v4-signing-enabled false --out $out aligned.apk
apksigner.bat verify --verbose $out
zipalign -c 4 $out
