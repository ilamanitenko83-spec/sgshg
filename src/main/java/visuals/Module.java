package visuals;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.Item;

public class Module {
    public static class Setting {
        final String name;
        final String[] options; // null = ползунок
        final float min, max, step;
        float value, initial;
        Setting(String name, float value, float min, float max, float step, String[] options) {
            this.name = name; this.value = this.initial = value; this.min = min; this.max = max; this.step = step; this.options = options;
        }
        String text() {
            if (options != null) return options[Math.max(0, Math.min(options.length - 1, (int) value))];
            return step >= 1 ? String.valueOf(Math.round(value)) : String.format(java.util.Locale.ROOT, "%.2f", value);
        }
        void drag(float part) {
            float v = min + Math.max(0, Math.min(1, part)) * (max - min);
            value = Math.max(min, Math.min(max, Math.round(v / step) * step));
        }
        float slide; // плавная ручка ползунка
        float part() { return max <= min ? 0 : (value - min) / (max - min); }
        boolean isColor() { return name.equals("Color") || name.equals("Fog") || name.equals("Sky"); }
    }

    final String name, category, description;
    final Item icon;
    boolean enabled;
    int key = -1;
    boolean keyWasDown, hud;
    float x, y, scale = 1;
    int width = 60, height = 16;
    float toggleAnim, hoverAnim, showAnim, listAnim, widthAnim; // для плавности
    private net.minecraft.world.item.ItemStack stack;
    final List<Setting> settings = new ArrayList<>();

    Module(String name, String category, Item icon, String description) {
        this.name = name; this.category = category; this.icon = icon; this.description = description;
    }

    Module at(float x, float y) { this.hud = true; this.x = x; this.y = y; return this; }
    Module num(String n, float v, float min, float max, float step) { settings.add(new Setting(n, v, min, max, step, null)); return this; }
    Module mode(String n, String... o) { settings.add(new Setting(n, 0, 0, o.length - 1, 1, o)); return this; }
    /** новые варианты всегда в конец списка: в конфиге хранится номер */
    Module color() {
        mode("Color", "Red", "Blue", "Purple", "Green", "White", "Rainbow", "Pink", "Orange", "Cyan", "Yellow", "Theme");
        Setting s = settings.get(settings.size() - 1);
        s.value = s.initial = 10;
        return this;
    }
    Module on() { enabled = true; return this; }
    Module bind(int k) { key = k; return this; }
    float get(int i) { return settings.get(i).value; }
    String pick(int i) { return settings.get(i).text(); }
    float get(String n) { for (Setting s : settings) if (s.name.equals(n)) return s.value; return 0; }
    String pick(String n) { for (Setting s : settings) if (s.name.equals(n)) return s.text(); return ""; }
    net.minecraft.world.item.ItemStack stack() {
        if (stack == null) stack = new net.minecraft.world.item.ItemStack(icon);
        return stack;
    }

    private Setting colorSetting;
    private String colorName() {
        if (colorSetting == null) for (Setting s : settings) if (s.name.equals("Color")) colorSetting = s;
        return colorSetting == null ? "Theme" : colorSetting.text();
    }
    int rgb() { return Visuals.palette(colorName()); }
    /** цвет в точке переливающегося градиента; один оборот = 1 */
    int rgb(double phase) { return Visuals.gradient(colorName(), phase); }
}
