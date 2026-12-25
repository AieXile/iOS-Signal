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
    private static final Pattern RESOURCE = Pattern.compile("    resource (0x\\w+) (\\S+).*");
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
                name = resource.group(2);
                result.put(name, name.startsWith("id/") ? resource.group(1) : "");
            } else if (name != null && !name.startsWith("id/")) {
                var value = VALUE.matcher(line);
                if (value.matches()) result.put(name, value.group(1));
            }
        }
        return result;
    }

    // Release builds shorten ZIP paths. Resolve the compiled entry by resource name.
    private static String filePath(Map<String,String> resources,String name)throws IOException{
        var file=Pattern.compile("\\(file\\) (\\S+).*").matcher(resources.getOrDefault(name,""));
        require(file.matches(),"Missing packaged file for "+name);
        return file.group(1);
    }

    private static String xmlTree(String aapt2, String apk, String resource) throws Exception {
        var file = Pattern.compile("\\(file\\) (\\S+) type=XML").matcher(resource);
        require(file.matches(), "Expected an XML resource in " + apk + ": " + resource);
        return dump(aapt2, "dump", "xmltree", "--file", file.group(1), apk)
                .replaceAll(" \\(line=\\d+\\)(?=\\R|$)", "");
    }

    private static void view(String xml,Map<String,String> resources,String id,String type)throws IOException{
        String current="";
        String target="=@"+resources.get("id/"+id);
        for(String line:xml.lines().toList()){
            if(line.stripLeading().startsWith("E: "))current=line.strip().substring(3);
            if(line.contains(":id(")&&line.stripTrailing().endsWith(target)&&current.endsWith(type))return;
        }
        throw new IOException("Missing "+type+" for "+id+" in mobile layout");
    }

    private static void require(boolean condition, String message) throws IOException {
        if (!condition) throw new IOException(message);
    }

    private static java.awt.Font variableFont(ZipFile app,String path,String text)throws Exception{
        var entry=app.getEntry(path);
        require(entry!=null,"Missing font "+path);
        byte[] bytes;
        try(var stream=app.getInputStream(entry)){bytes=stream.readAllBytes();}
        var font=java.awt.Font.createFont(java.awt.Font.TRUETYPE_FONT,new java.io.ByteArrayInputStream(bytes));
        require(font.canDisplayUpTo(text)==-1,"Incomplete font "+path);
        // A static subset renders normally at 400 but silently ignores the slider.
        var data=java.nio.ByteBuffer.wrap(bytes);
        int fvar=0;
        boolean variations=false;
        for(int i=0;i<data.getShort(4);i++){
            int pos=12+16*i;
            if(data.getInt(pos)==0x66766172)fvar=data.getInt(pos+8); // fvar
            if(data.getInt(pos)==0x67766172)variations=true; // gvar
        }
        require(fvar!=0&&variations&&data.getShort(fvar+8)==1,"Expected one variation axis in "+path);
        int axis=fvar+data.getShort(fvar+4);
        require(data.getInt(axis)==0x77676874 && data.getInt(axis+4)<=100*65536
                && data.getInt(axis+8)==400*65536 && data.getInt(axis+12)>=900*65536,
                "Unexpected wght range in "+path);
        return font;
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

        String silent = xmlTree(aapt2, apk, all.get("drawable/clock_silent"));
        require(silent.contains("E: vector") && silent.contains("M 7.63 4.58") && silent.contains("M 5.65 8.32")
                && silent.contains("M 8.67 19.32") && silent.contains("M 3.55 3.36 L 20.65 20.46")
                && silent.contains("strokeLineCap"), "Missing silent bell, clapper or diagonal slash");
        String vibration = xmlTree(aapt2, apk, all.get("drawable/clock_vibrate"));
        require(vibration.contains("E: vector") && vibration.contains("M 15.75 2")
                && vibration.contains("m -2.5 16") && vibration.contains("m 6.88 -10.43")
                && vibration.contains("m -17.5 0"), "Missing phone, home indicator or vibration waves");
        try (var app = new ZipFile(Path.of(apk).toFile())) {
            variableFont(app,filePath(all,"font/network_marks"),"45GA+");
            variableFont(app,filePath(all,"font/return_latin"),"ABCdef012…");
            var face=variableFont(app,filePath(all,"font/battery_digits"),"0123456789%").deriveFont(32f);
            var context=new java.awt.font.FontRenderContext(null,true,true);
            var glyphs=face.createGlyphVector(context,"0123456789");
            for(int i=1;i<10;i++)
                require(glyphs.getGlyphMetrics(i).getAdvance()==glyphs.getGlyphMetrics(0).getAdvance(),
                        "Battery digits should have equal advances");
            System.out.println("Verified variable network marks and tabular battery digits (100-900)");
            for(String icon:new String[]{"alarm","headphones","moon"}){
                String path=filePath(all,"raw/clock_"+icon);
                require(app.getEntry(path)!=null,"Missing clock artwork "+path);
                try(var stream=app.getInputStream(app.getEntry(path))){
                    var img=javax.imageio.ImageIO.read(stream);
                    require(img!=null&&img.getWidth()==148&&img.getHeight()==60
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
            for (String name : new String[]{"id/navigation_bar_view","layout/navigation_bar",
                    "id/home_handle","layout/home_handle","dimen/navigation_handle_radius",
                    "dimen/navigation_handle_height","dimen/navigation_handle_bottom","dimen/navigation_home_handle_width"})
                require(host.containsKey(name), "Missing SystemUI gesture handle resource: " + name);
            String nav = xmlTree(aapt2, args[2], host.get("layout/navigation_bar"));
            require(nav.contains("E: com.oplusos.systemui.navigationbar.OplusNavigationBarView")
                    && nav.contains(host.get("id/navigation_bar_view")), "Unexpected navigation bar host");
            String handle = xmlTree(aapt2, args[2], host.get("layout/home_handle"));
            require(handle.contains("E: com.oplus.systemui.navigationbar.gesture.sidegesture.OplusNavigationHandle"),
                    "Unexpected gesture handle view");
            System.out.println("Verified gesture handle layout and dimensions");
            for (String id : new String[]{"battery_icon_view","battery_charge_icon","battery_percentage_view",
                    "status_bar","clock_for_fake","notification_icon_area","notificationIcons",
                    "status_bar_end_side_content","system_icons","statusIcons","dynamic_icon_group"})
                require(host.containsKey("id/"+id), "Missing SystemUI status bar view: "+id);
            boolean images=host.containsKey("id/mobile_type")&&host.containsKey("id/mobile_roaming")
                    &&!host.containsKey("id/mobile_type_text");
            String layout="layout/oplus_status_bar_mobile_signal_group"+(images?"":"_o17");
            String mobile=xmlTree(aapt2,args[2],host.getOrDefault(layout,""));
            require(mobile.contains("OplusModernStatusBarMobileView"),"Incorrect mobile host");
            view(mobile,host,"mobile_group","LinearLayout");
            view(mobile,host,"mobile_signal","ImageView");
            view(mobile,host,"data_inout","ImageView");
            view(mobile,host,"mobile_roaming_large","ImageView");
            view(mobile,host,images?"mobile_type":"mobile_type_text",images?"ImageView":"TextView");
            view(mobile,host,images?"mobile_roaming":"mobile_roaming_text",images?"ImageView":"TextView");
            for(String id:new String[]{"wifi_signal","status_bar_view_state_tag"})
                require(host.containsKey("id/"+id),"Missing signal view: "+id);
            if(images){
                String big=xmlTree(aapt2,args[2],host.getOrDefault(layout+"_big_fiveg",""));
                view(big,host,"mobile_type_alone","ImageView");
                view(big,host,"data_inout_alone","ImageView");
                String wifi=xmlTree(aapt2,args[2],host.getOrDefault("layout/status_bar_wifi_group_inner",""));
                for(String id:new String[]{"wifi_signal","wifi_inout","wifi_left"})view(wifi,host,id,"ImageView");
                for(String label:new String[]{"stat_signal_connected_5g","stat_signal_connected_4gp_lte_big",
                        "stat_sys_data_fully_connected_5g_a","stat_sys_data_fully_connected_5g_plus"})
                    require(host.containsKey("drawable/"+label),"Missing image label: "+label);
            }
            int matched=0;
            for(String name:names){
                if(images&&(name.contains("_signal_stacked_")||name.equals("drawable/stat_signal_wifi_double_os17")
                        ||name.startsWith("string/oplus_status_bar_wifi_")||name.equals("dimen/status_bar_wifi_left_text_margin_end")))continue;
                String target=images?name.replaceFirst("_os17$",""):name;
                require(host.containsKey(target),"Missing in SystemUI: "+target);
                matched++;
            }
            System.out.println(matched+" SystemUI resource names matched, "+layout+" verified");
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
