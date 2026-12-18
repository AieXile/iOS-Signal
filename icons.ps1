param([Parameter(Mandatory)][string]$Dir)

# Coordinates for the dedicated 10x16 battery_charge_icon drawable.
$bolt = 'M6.41,3.04 C6.75,2.68 7.26,2.94 7.08,3.45 L5.78,6.81 H7.97 C8.48,6.81 8.6,7.23 8.27,7.59 L3.59,12.96 C3.25,13.32 2.74,13.06 2.92,12.55 L4.22,9.19 H2.03 C1.52,9.19 1.4,8.77 1.73,8.41 Z'
function Write-StatusVector($Name, $Width, $Height, $Paths) {
    $xml = @"
<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="${Width}dp" android:height="${Height}dp" android:viewportWidth="$Width" android:viewportHeight="$Height">
$Paths
</vector>
"@
    Set-Content -LiteralPath "$Dir/$Name.xml" -Value $xml -Encoding utf8NoBOM
}

function Get-BoltPaths([bool]$Wireless, [bool]$Cutout) {
    $edge = if ($Cutout) {'android:strokeColor="#FF000000" android:strokeWidth="1.74" android:strokeLineJoin="round"'} else {''}
    $path = "<path android:fillColor='#FF000000' $edge android:pathData='$bolt'/>"
    if (!$Wireless) { return $path }
    $weight = if ($Cutout) {'2.6'} else {'0.95'}
    return @"
<group android:translateX="4">$path</group>
<path android:strokeColor="#FF000000" android:strokeLineCap="round" android:strokeWidth="$weight" android:pathData="M4.29,5.8 Q3.12,8 4.29,10.2 M13.71,5.8 Q14.88,8 13.71,10.2"/>
<path android:strokeColor="#88000000" android:strokeLineCap="round" android:strokeWidth="$weight" android:pathData="M2.34,4.58 Q0.43,8 2.34,11.42 M15.66,4.58 Q17.57,8 15.66,11.42"/>
"@
}

# LocationBasedBatteryViewModel selects these when the percentage is inside.
# Keep the reverse-charging indicator distinct and untouched.
foreach ($mode in 'normal','super_vooc','wireless_normal','wireless_vooc') {
    $wireless = $mode -like 'wireless*'
    $width = if ($wireless) {18} else {10}
    Write-StatusVector "stat_charge_$mode" $width 16 (Get-BoltPaths $wireless $false)
}

# The alternate battery-content branch uses a 29x16 viewport and a cutout.
foreach ($mode in 'normal','fast','wireless_normal','wireless_fast') {
    $wireless = $mode -like 'wireless*'
    $dx = if ($wireless) {'5.5'} else {'8.5'}
    foreach ($suffix in '','_bg') {
        $paths = Get-BoltPaths $wireless ($suffix -eq '_bg')
        Write-StatusVector "stat_battery_horizontal_out_${mode}_charge$suffix" 29 16 "<group android:translateX='$dx'>$paths</group>"
    }
}
Copy-Item "$Dir/stat_battery_horizontal_bg.xml" "$Dir/stat_battery_horizontal_progress_bg.xml"
Copy-Item "$Dir/stat_battery_horizontal_percent_out_bg.xml" "$Dir/stat_battery_horizontal_percent_out_no_padding_bg.xml"

# Transparent slots keep SystemUI's measured sizes and the assistant's layout.
$blank = '<path android:fillColor="#00000000" android:pathData="M0,0 H1 V1 H0 Z"/>'
Write-StatusVector stat_battery_horizontal_frame 22 12 $blank
foreach ($kind in 'in','out','inout','none') {
    Write-StatusVector "stat_signal_activity_wifi_${kind}_os17" 23 16 $blank
}
foreach ($kind in '6','6e','7','double','double_os17','passpoint') {
    Write-StatusVector "stat_signal_wifi_$kind" 1 1 $blank
}
foreach ($kind in '2g','3g','3gp','4g','4gp','e','g','h','h_p') {
    $width = if ($kind -in '3g','3gp','h','h_p') {'20.667'} else {'21'}
    Write-StatusVector "stat_signal_connected_${kind}_lte_big" $width 12 $blank
}
foreach ($kind in 'lte_big','lte_plus_big') {
    Write-StatusVector "stat_signal_connected_$kind" 21 12 $blank
}
Write-StatusVector stat_signal_connected_5g 22 16 $blank
foreach ($kind in 'a','plus','plus_plus','e') {
    $w,$h = if ($kind -eq 'e') {21,12} else {22,16}
    Write-StatusVector "stat_sys_data_fully_connected_5g_$kind" $w $h $blank
}
foreach ($kind in 'roma_lte','soft_roma_lte') {
    Write-StatusVector "stat_signal_$kind" '0.1' '0.1' $blank
}
Write-StatusVector stat_signal_signal_null_lte 14 14 '<path android:strokeColor="#FF000000" android:strokeWidth="1.4" android:strokeLineCap="round" android:pathData="M7,1.3 A5.7,5.7 0,1 1,6.99,1.3 Z M3.1,10.9 L10.9,3.1"/>'
