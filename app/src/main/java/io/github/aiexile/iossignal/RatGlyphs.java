package io.github.aiexile.iossignal;

import android.graphics.Path;

// SF Pro, weight 760. Device glyph outlines for the five network marks only.
final class RatGlyphs {
    static Path four(){
        Path p=new Path();
        p.moveTo(707,1443);
        p.lineTo(1018,1443);
        p.lineTo(1018,1185);
        p.lineTo(1203,1185);
        p.lineTo(1203,927);
        p.lineTo(1018,927);
        p.lineTo(1018,0);
        p.lineTo(562,0);
        p.quadTo(504,89,447,180);
        p.quadTo(390,271,333,363);
        p.quadTo(277,455,220,550);
        p.quadTo(164,644,109,740);
        p.quadTo(54,836,0,933);
        p.lineTo(0,1185);
        p.lineTo(707,1185);
        p.close();
        p.moveTo(289,937);
        p.lineTo(289,920);
        p.quadTo(326,851,366,782);
        p.quadTo(406,713,448,643);
        p.quadTo(489,574,531,506);
        p.quadTo(573,437,615,371);
        p.quadTo(657,305,698,241);
        p.lineTo(715,241);
        p.lineTo(715,937);
        p.close();
        return p;
    }
    static Path five(){
        Path p=new Path();
        p.moveTo(541,1481);
        p.quadTo(706,1481,832,1416);
        p.quadTo(957,1352,1028,1236);
        p.quadTo(1098,1120,1098,967);
        p.lineTo(1098,965);
        p.quadTo(1098,827,1039,721);
        p.quadTo(979,615,875,554);
        p.quadTo(770,493,635,493);
        p.quadTo(566,493,507,513);
        p.quadTo(447,532,402,568);
        p.quadTo(356,603,328,652);
        p.lineTo(310,652);
        p.lineTo(342,256);
        p.lineTo(1011,256);
        p.lineTo(1011,0);
        p.lineTo(89,0);
        p.lineTo(24,860);
        p.lineTo(303,860);
        p.quadTo(315,837,333,816);
        p.quadTo(350,796,371,780);
        p.quadTo(405,752,448,738);
        p.quadTo(492,723,543,723);
        p.quadTo(616,723,672,755);
        p.quadTo(728,786,761,842);
        p.quadTo(793,898,793,971);
        p.lineTo(793,973);
        p.quadTo(793,1046,761,1102);
        p.quadTo(729,1159,672,1191);
        p.quadTo(616,1223,542,1223);
        p.quadTo(477,1223,426,1199);
        p.quadTo(374,1175,341,1134);
        p.quadTo(308,1093,296,1044);
        p.lineTo(295,1037);
        p.lineTo(0,1037);
        p.lineTo(1,1052);
        p.quadTo(10,1173,78,1270);
        p.quadTo(146,1367,265,1424);
        p.quadTo(383,1481,541,1481);
        p.close();
        return p;
    }
    static Path g(){
        Path p=new Path();
        p.moveTo(699,1518);
        p.quadTo(848,1518,968,1475);
        p.quadTo(1088,1431,1172,1349);
        p.quadTo(1256,1267,1301,1151);
        p.quadTo(1345,1035,1345,889);
        p.lineTo(1345,705);
        p.lineTo(734,705);
        p.lineTo(734,937);
        p.lineTo(1028,937);
        p.lineTo(1027,963);
        p.quadTo(1023,1047,982,1111);
        p.quadTo(941,1174,870,1209);
        p.quadTo(798,1244,705,1244);
        p.quadTo(620,1244,551,1210);
        p.quadTo(482,1177,434,1113);
        p.quadTo(385,1049,359,959);
        p.quadTo(333,869,333,755);
        p.lineTo(333,753);
        p.quadTo(333,605,376,498);
        p.quadTo(419,390,500,332);
        p.quadTo(580,274,691,274);
        p.quadTo(811,274,895,332);
        p.quadTo(979,389,1006,491);
        p.lineTo(1009,500);
        p.lineTo(1332,500);
        p.lineTo(1330,490);
        p.quadTo(1310,345,1224,234);
        p.quadTo(1138,124,1001,62);
        p.quadTo(864,0,691,0);
        p.quadTo(479,0,324,92);
        p.quadTo(169,185,84,354);
        p.quadTo(0,524,0,757);
        p.lineTo(0,759);
        p.quadTo(0,936,48,1076);
        p.quadTo(96,1217,187,1315);
        p.quadTo(277,1414,407,1466);
        p.quadTo(536,1518,699,1518);
        p.close();
        return p;
    }
    static Path a(){
        Path p=new Path();
        p.moveTo(0,1443);
        p.lineTo(343,1443);
        p.lineTo(681,300);
        p.lineTo(776,300);
        p.lineTo(776,0);
        p.lineTo(495,0);
        p.close();
        p.moveTo(274,1106);
        p.lineTo(1099,1106);
        p.lineTo(1022,865);
        p.lineTo(352,865);
        p.close();
        p.moveTo(1038,1443);
        p.lineTo(1381,1443);
        p.lineTo(886,0);
        p.lineTo(700,0);
        p.lineTo(700,300);
        p.close();
        return p;
    }
    static Path plus(){
        Path p=new Path();
        p.moveTo(0,694);
        p.lineTo(1141,694);
        p.lineTo(1141,411);
        p.lineTo(0,411);
        p.close();
        p.moveTo(429,1106);
        p.lineTo(712,1106);
        p.lineTo(712,0);
        p.lineTo(429,0);
        p.close();
        return p;
    }
}
