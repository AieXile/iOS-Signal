package cn.aiexile.pui.networktext;

final class Protocol {
    static final String APP="cn.aiexile.pui.networktext", SYSTEM="com.android.systemui",
        RESPONSE=APP+".DIAGNOSTIC", CHANNEL="assistant_status", VERSION="2.7";
    static String label(String name){
        return switch(name){
            case "FourGPlus","LTEPlus","FourDotFiveGPlus" -> "4G+";
            case "FiveGA" -> "5GA";
            case "NR5GPlus","FiveGPlus","FiveGPlusPlus" -> "5G+";
            case "FourG","LTE","FourDotFiveG" -> "4G";
            case "FiveG","FiveGBasic","FiveGSA","NR5G","FiveDotFiveG","FiveGUC","FiveGUWB",
                 "FiveGE","LTECA5GE","Tigo5GConnected","Tigo5GNotRestricted" -> "5G";
            default -> "";
        };
    }
}
