package com.crazerium.waymark.quest.reward;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import com.crazerium.waymark.quest.BuiltinTypes;
import com.crazerium.waymark.quest.EditorField;
import com.crazerium.waymark.quest.Quest;
import com.crazerium.waymark.quest.RewardType;
import com.crazerium.waymark.util.JsonUtil;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** One claim for an entire set. ChoiceReward's normal server checks apply to the set index. */
public final class KitReward extends ChoiceReward {

    private final List<List<ItemStack>> kits = new ArrayList<>();

    public KitReward(Quest quest, long id) {
        super(quest, id);
    }

    @Override
    public RewardType<?> getType() {
        return BuiltinTypes.KIT_REWARD;
    }

    @Override
    public List<EditorField> editorFields() {
        return Arrays.asList(EditorField.itemList("kit1"), EditorField.itemList("kit2"), EditorField.itemList("kit3"));
    }

    @Override
    public String getTitle() {
        return StatCollector.translateToLocal("waymark.reward.kit");
    }

    public List<List<ItemStack>> getKits() {
        return Collections.unmodifiableList(kits);
    }

    @Override
    public void claim(EntityPlayerMP player, int choice) {
        if (choice < 0 || choice >= kits.size()) return;
        for (ItemStack item : kits.get(choice)) ItemReward.give(player, item, item.stackSize);
    }

    @Override
    public void writeJson(JsonObject json) {
        int i = 0;
        for (List<ItemStack> kit : kits) {
            JsonArray array = new JsonArray();
            for (ItemStack item : kit) array.add(JsonUtil.writeStack(item));
            json.add("kit" + (++i), array);
        }
    }

    @Override
    public void readJson(JsonObject json) {
        kits.clear();
        List<ItemStack> icons = new ArrayList<>();
        for (int i = 1; i <= 3; i++) {
            List<ItemStack> items = new ArrayList<>();
            for (JsonElement element : JsonUtil.getArray(json, "kit" + i)) {
                if (!element.isJsonObject()) continue;
                ItemStack stack = JsonUtil.readStack(element.getAsJsonObject());
                if (stack != null && stack.stackSize > 0) items.add(stack);
            }
            if (!items.isEmpty()) {
                kits.add(Collections.unmodifiableList(items));
                icons.add(items.get(0));
            }
        }
        setChoices(icons);
    }
}
