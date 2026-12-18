param(
    [string]$Apk="$PSScriptRoot/../aligned.apk",
    [string]$SystemUI,
    [string]$Reference,
    [string]$Aapt2="$env:LOCALAPPDATA/Android/Sdk/build-tools/37.0.0/aapt2.exe"
)
$ErrorActionPreference='Stop'
$PSNativeCommandUseErrorActionPreference=$true
function Get-StyleResources([string]$File){
    $result=@{}
    $name=$null
    & $Aapt2 dump resources $File | ForEach-Object {
        if($_ -match '^    resource 0x\w+ (\S+)'){
            $name=$Matches[1]
            $result[$name]=''
        }elseif($name -and $_ -match '^      \(\) (.+)$'){
            $result[$name]=$Matches[1]
        }
    }
    return $result
}
$all=Get-StyleResources $Apk
$style=@($all.Keys -match '^(drawable/stat_|dimen/|string/oplus_status_bar_wifi_)')
if(($style -like 'drawable/*').Count -ne 74 -or ($style -like 'dimen/*').Count -ne 11 -or
   ($style -like 'string/*').Count -ne 4 -or 'drawable/stat_charge_wireless_reverse' -in $style){
    throw 'Unexpected status bar resource set'
}
if($all['string/title'] -ne '"iOS 27 状态栏"'){throw 'Unexpected app title'}
if($SystemUI){
    $hostResources=Get-StyleResources $SystemUI
    foreach($key in $style){
        if(!$hostResources.ContainsKey($key)){throw "Missing in SystemUI: $key"}
    }
    Write-Host "$($style.Count) SystemUI names matched"
}
if($Reference){
    # Pass the overlay APK extracted from the original 1.0.4 module.
    $expected=Get-StyleResources $Reference
    if($expected.Count -ne $style.Count){throw 'Different resource count'}
    $app=[IO.Compression.ZipFile]::OpenRead((Resolve-Path $Apk))
    $overlay=[IO.Compression.ZipFile]::OpenRead((Resolve-Path $Reference))
    try{
        foreach($key in $style){
            if(!$expected.ContainsKey($key) -or $expected[$key] -cne $all[$key]){throw "Changed: $key"}
            if($key -notlike 'drawable/*'){continue}
            $path="res/$key.xml"
            $one=$app.GetEntry($path)
            $two=$overlay.GetEntry($path)
            if(!$one -or !$two -or $one.Length -ne $two.Length -or $one.Crc32 -ne $two.Crc32){
                throw "Changed drawable: $path"
            }
        }
        Write-Host '74 compiled drawables, 11 dimensions and 4 strings matched the original overlay'
    }finally{$app.Dispose();$overlay.Dispose()}
}
