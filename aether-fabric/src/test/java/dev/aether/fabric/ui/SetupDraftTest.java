package dev.aether.fabric.ui;

import dev.aether.module.setting.Setting;
import java.util.Arrays;
import static dev.aether.module.setting.Setting.SettingType.*;

public final class SetupDraftTest {
    public static void main(String[] args) {
        Setting<Boolean> fill = new Setting<>("fill","Fill",BOOLEAN,false);
        Setting<Integer> thickness = new Setting<>("thickness","Thickness",NUMBER,2).range(1,8,1);
        Setting<Integer> color = new Setting<>("color","Color",COLOR,0x8852beeb);
        Setting<Integer> bind = new Setting<>("keybind","Keybind",KEYBIND,2);
        int[] updates = {0};
        fill.onChange(() -> updates[0]++);
        SetupDraft block = new SetupDraft(Arrays.asList(fill,thickness,color,bind),false);
        if (block.size()!=3 || block.enabled) throw new AssertionError("block controls");
        block.enabled=true;
        block.adjust(0,1);
        for (int i=0;i<10;i++) block.adjust(1,1);
        block.color(2,0x33ff566a);
        if (fill.value() || thickness.value()!=2 || updates[0]!=0) throw new AssertionError("premature save");

        Setting<String> shape = new Setting<>("shape","Shape",CHOICE,"Dot").choices("Cross","Dot","T");
        SetupDraft crosshair = new SetupDraft(Arrays.asList(shape),true);
        crosshair.adjust(0,1);
        crosshair.adjust(0,1);
        if (!"Cross".equals(crosshair.text("shape"))) throw new AssertionError("wrap");
        crosshair.reset();
        if (!"Dot".equals(crosshair.text("shape")) || !block.flag("fill") || !block.enabled)
            throw new AssertionError("isolation");
        block.commit();
        if (!fill.value() || thickness.value()!=8 || color.value()!=0x33ff566a || updates[0]!=1)
            throw new AssertionError("finish");

        Setting<Boolean> global = new Setting<>("inheritStyle","Inherit",BOOLEAN,true);
        Setting<Integer> x = new Setting<>("xFine","Position",NUMBER,12).range(-1,10000,1);
        SetupDraft hud = new SetupDraft(Arrays.asList(global,x,color),true);
        hud.color(1,0xff000000);
        if (hud.size()!=2 || hud.flag("inheritStyle") || !global.value()) throw new AssertionError("local override");
        System.out.println("SetupDraftTest passed");
    }
}
