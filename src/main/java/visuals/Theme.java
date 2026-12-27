package visuals;

/** два цвета, которые перетекают друг в друга по всему моду */
class Theme {
    static final String[] NAMES = {"Crimson", "Sunset", "Violet", "Ocean", "Mint", "Ice", "Candy", "Gold", "Mono", "Rainbow"};
    private static final int[][] COLORS = {
            {0xFF2838, 0xFF7A5C}, {0xFF5E3A, 0xFFC247}, {0x8A4BFF, 0xE36BFF}, {0x2F7BFF, 0x2FE3E0}, {0x1FD98A, 0xB6F25C},
            {0x7CC8FF, 0xF2FAFF}, {0xFF5FA8, 0x8F7BFF}, {0xFFB020, 0xFFF0A0}, {0xFFFFFF, 0x8C8C98}, {0, 0}};

    static double time() { return System.currentTimeMillis() % 100_000_000L / 1000.0 * Visuals.m("Theme").get("Flow"); }

    /** 0..1..0 за один оборот, со временем волна бежит */
    static float wave(double phase) { return (float) (0.5 - 0.5 * Math.cos((phase - time() * 0.25) * Math.PI * 2)); }

    static int color(int preset, float t) {
        if (preset == 9) return Draw.hsv(t * 0.5f + (float) (time() * 0.08 % 1), 0.65f, 1);
        return Draw.mix(COLORS[preset][0], COLORS[preset][1], t) & 0xFFFFFF;
    }

    // градиент каждого цвета считается один раз в 8 мс, дальше берётся готовым из таблицы
    private static final int STEPS = 256;
    private static final class Table { final int[] rgb = new int[STEPS]; int frame = -1; }
    private static final java.util.Map<String, Table> tables = new java.util.HashMap<>();
    private static Table own;

    private static int[] table(String name) {
        Table t = name.equals("Theme") && own != null ? own : tables.computeIfAbsent(name, k -> new Table());
        if (own == null && name.equals("Theme")) own = t;
        if (t.frame != Draw.frame) {
            t.frame = Draw.frame;
            for (int i = 0; i < STEPS; i++) t.rgb[i] = Visuals.gradientNow(name, (double) i / STEPS);
        }
        return t.rgb;
    }

    static int look(String name, double phase) { return table(name)[(int) Math.floor(phase * STEPS) & STEPS - 1]; }

    static int at(double phase) { return look("Theme", phase); }

    static int now(double phase) { return color((int) Visuals.m("Theme").get("Preset"), wave(phase)); }

    /** сколько раз в секунду перестраиваются эффекты в мире; между этим видеокарта рисует готовое */
    static int worldRate() { return quality() == 0 ? 60 : quality() == 1 ? 120 : 240; }

    /** 0 = Low, 1 = Medium, 2 = High */
    static int quality() { return (int) Visuals.m("Theme").get("Quality"); }

    /** неподвижные края градиента, для меню */
    static int a() { return color((int) Visuals.m("Theme").get("Preset"), 0); }
    static int b() { return color((int) Visuals.m("Theme").get("Preset"), 1); }
}
