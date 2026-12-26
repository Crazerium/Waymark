package cpw.mods.fml.common.registry;

import java.util.BitSet;

import net.minecraft.item.Item;

/** Register a named stack for serialization tests without starting FML's LaunchClassLoader in JUnit. */
public final class WaymarkTestItems {

    public static final Item MACHINE = new Item();

    static {
        GameData.getItemRegistry()
            .add(31000, "waymark_test:machine", MACHINE, new BitSet());
    }

    private WaymarkTestItems() {}
}
