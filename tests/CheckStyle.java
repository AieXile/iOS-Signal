import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

class CheckStyle {
    // AndroidX also contributes dimensions to the merged APK. Only these belong to SystemUI.
    private static final String STATUS_DIMEN = "dimen/(?:status_bar_|signal_cluster_battery_|battery_).*";
    private static final Pattern RESOURCE = Pattern.compile("    resource 0x\\w+ (\\S+).*");
    private static final Pattern VALUE = Pattern.compile("      \\(\\) (.+)");

    private static String dump(String... command) throws Exception {
        var process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        String output;
        try (var stream = process.getInputStream()) {
            output = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        require(process.waitFor() == 0, "aapt2 dump failed for " + command[command.length - 1]);
        return output;
    }

    private static Map<String, String> resources(String aapt2, String apk) throws Exception {
        String output = dump(aapt2, "dump", "resources", apk);
        Map<String, String> result = new HashMap<>();
        String name = null;
        for (String line : output.lines().toList()) {
            var resource = RESOURCE.matcher(line);
            if (resource.matches()) {
                name = resource.group(1);
                result.put(name, "");
            } else if (name != null) {
                var value = VALUE.matcher(line);
                if (value.matches()) result.put(name, value.group(1));
            }
        }
        return result;
    }

    private static String xmlTree(String aapt2, String apk, String resource) throws Exception {
        var file = Pattern.compile("\\(file\\) (\\S+) type=XML").matcher(resource);
        require(file.matches(), "Expected an XML resource in " + apk + ": " + resource);
        return dump(aapt2, "dump", "xmltree", "--file", file.group(1), apk)
                .replaceAll(" \\(line=\\d+\\)(?=\\R|$)", "");
    }

    private static void require(boolean condition, String message) throws IOException {
        if (!condition) throw new IOException(message);
    }

    public static void main(String[] args) throws Exception {
        String aapt2 = args[0];
        String apk = args[1];
        Map<String, String> all = resources(aapt2, apk);
        var drawables = all.keySet().stream().filter(name -> name.startsWith("drawable/stat_")).sorted().toList();
        var dimensions = all.keySet().stream().filter(name -> name.matches(STATUS_DIMEN)).toList();
        var strings = all.keySet().stream().filter(name -> name.startsWith("string/oplus_status_bar_wifi_")).toList();
        require(drawables.size() == 74 && dimensions.size() == 11 && strings.size() == 4
                && !drawables.contains("drawable/stat_charge_wireless_reverse"), "Unexpected status bar resource set");
        require("\"iOS 27 状态栏\"".equals(all.get("string/title")), "Unexpected app title");

        for (var name : new String[]{"stat_signal_signal_null_lte", "stat_signal_lte_signal_stacked_primary_noservice"}) {
            String xml = xmlTree(aapt2, apk, all.get("drawable/" + name));
            String path = xml.lines().filter(line -> line.contains(":pathData(")).findFirst().orElse("").split(" \\(Raw:", 2)[0];
            require(xml.contains("=#40000000") && path.chars().filter(ch -> ch == 'M').count() == 4
                    && path.split("a1.55,", -1).length == 9, "Expected four muted dots in " + name);
            String center = name.equals("stat_signal_signal_null_lte") ? "12.856" : "5.25";
            for (int x : new int[]{0, 5, 10, 15})
                require(path.contains("M" + x + ".45," + center + "a"), "Unexpected dot position in " + name);
        }

        String vibration = xmlTree(aapt2, apk, all.get("drawable/clock_vibrate"));
        require(vibration.contains("E: vector") && vibration.contains("M 15.75 2")
                && vibration.contains("m -2.5 16") && vibration.contains("m 6.88 -10.43")
                && vibration.contains("m -17.5 0"), "Missing phone, home indicator or vibration waves");
        try (var app = new ZipFile(Path.of(apk).toFile())) {
            for(String icon:new String[]{"alarm","headphones","location","moon","silent"}){
                String path="res/raw/clock_"+icon+".png";
                require(app.getEntry(path)!=null,"Missing clock artwork "+path);
                try(var stream=app.getInputStream(app.getEntry(path))){
                    var img=javax.imageio.ImageIO.read(stream);
                    require(img!=null&&img.getWidth()==148&&img.getHeight()==(icon.equals("silent")?72:60)
                            &&img.getColorModel().hasAlpha(),"Unexpected mask dimensions "+path);
                }
            }
            for (String name : new String[]{"java_init.list", "module.prop", "scope.list"}) {
                require(app.getEntry("META-INF/xposed/" + name) != null, "Missing LSPosed metadata: " + name);
            }
        }
        var style = Pattern.compile("drawable/stat_.*|" + STATUS_DIMEN + "|string/oplus_status_bar_wifi_.*");
        var names = all.keySet().stream().filter(name -> style.matcher(name).matches()).sorted().toList();
        if (!args[2].isEmpty()) {
            var host = resources(aapt2, args[2]);
            for (String name : names) require(host.containsKey(name), "Missing in SystemUI: " + name);
            System.out.println(names.size() + " SystemUI resource names matched");
        }
        if (!args[3].isEmpty()) {
            var expected = resources(aapt2, args[3]);
            require(expected.keySet().stream().filter(name -> style.matcher(name).matches()).count() == names.size(),
                    "Different status bar resource count");
            for (String name : names) {
                require(expected.containsKey(name), "Missing reference resource: " + name);
                if (name.startsWith("drawable/")) {
                    String actual = xmlTree(aapt2, apk, all.get(name));
                    String original = xmlTree(aapt2, args[3], expected.get(name));
                    require(actual.equals(original), "Changed drawable: " + name);
                } else {
                    require(Objects.equals(expected.get(name), all.get(name)), "Changed resource: " + name);
                }
            }
            System.out.println(names.size() + " resources matched the reference APK");
        }
        System.out.println("Verified 74 status drawables, 11 dimensions, 4 strings and LSPosed metadata");
    }
}
