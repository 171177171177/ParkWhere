/**
 * Standalone check of GeoLabel.fit(): same algorithm, no Android deps, so the
 * shortening rules can be verified without a device.
 *
 * Run: javac FitTest.java && java FitTest
 */
public class FitTest {

    static final int LABEL_MAX = 30;

    static String fit(String s, int max) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        if (t.length() == 0) {
            return null;
        }
        String noAdmin = t
                .replaceFirst("^[\\u4e00-\\u9fa5A-Za-z0-9]{2,8}?(?:省|自治区|特别行政区)", "")
                .replaceFirst("^[\\u4e00-\\u9fa5A-Za-z0-9]{2,8}?(?:市|地区|自治州)", "")
                .replaceFirst("^[\\u4e00-\\u9fa5A-Za-z0-9]{2,8}?(?:区|县|旗)", "");
        if (noAdmin.length() >= 2 && noAdmin.length() < t.length()) {
            t = noAdmin.trim();
        }
        if (t.length() <= max) {
            return t;
        }
        return t.substring(0, Math.max(1, max - 1)) + "…";
    }

    public static void main(String[] args) {
        String[][] cases = {
            {"昆明理工大学呈贡校区艺术与设计学院", "昆明理工大学呈贡校区艺术与设计学院"},
            {"昆明理工大学呈贡校区图书馆", "昆明理工大学呈贡校区图书馆"},
            {"昆明理工大学呈贡校区（北区）", "昆明理工大学呈贡校区（北区）"},
            {"云南省昆明市呈贡区聚贤街", "聚贤街"},
            {"上海市浦东新区世纪大道100号", "世纪大道100号"},
            {"北京市海淀区中关村大街1号", "中关村大街1号"},
            {"怡园", "怡园"},
            {"体育场", "体育场"},
            {"昆明理工大学", "昆明理工大学"},
            {"云南省昆明市五华区学府路121号3单元", "学府路121号3单元"},
            {"昆明理工大学呈贡校区怡园食堂 · 聚贤街", "昆明理工大学呈贡校区怡园食堂 · 聚贤街"},
            {"XX市XX区XX路XX号XX大厦XX层XX室停车场入口", "XX路XX号XX大厦XX层XX室停车场入口"},
            {"西城区西长安街天安门广场", "西长安街天安门广场"},
        };
        int bad = 0;
        for (String[] c : cases) {
            String got = fit(c[0], LABEL_MAX);
            boolean ok = got != null && got.equals(c[1]);
            if (!ok) {
                bad++;
            }
            System.out.printf("%s  len=%-2d  %-34s -> %s%n",
                    ok ? "ok  " : "FAIL", got == null ? 0 : got.length(), c[0], got);
        }
        System.out.println(bad == 0 ? "all cases pass" : bad + " case(s) failed");
    }
}
