package com.stillhere;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Everything about the story that must survive quitting the world. */
public class Story extends SavedData {
    public int episode = 1;
    public int nights;            // nights slept in this episode
    public int totalNights;
    public int playTicks;
    public int nightsPerEpisode = 2;
    public boolean houseEdits = true;
    public boolean jumpscares = true;
    public int trust;              // how you have treated him; changes the ending
    public String friendName = "Alex_R";
    public BlockPos base, room, village;
    public final Set<String> flags = new HashSet<>();
    public final List<String> log = new ArrayList<>();

    public final List<String> heard = new ArrayList<>();

    /** Things players typed, which he will later say back. */
    public void hear(String text) {
        heard.add(text);
        if (heard.size() > 12) heard.remove(0);
        setDirty();
    }

    public static Story get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(Story::load, Story::new, StillHere.MODID);
    }

    public boolean has(String flag) {
        return flags.contains(flag);
    }

    /** True only the first time it is called for a flag. */
    public boolean once(String flag) {
        boolean added = flags.add(flag);
        if (added) setDirty();
        return added;
    }

    public void remember(String what) {
        String entry = "Day " + (totalNights + 1) + ": " + what;
        if (!log.contains(entry)) {
            log.add(entry);
            if (log.size() > 60) log.remove(0);
            setDirty();
        }
    }

    public static Story load(CompoundTag tag) {
        Story s = new Story();
        s.episode = tag.getInt("episode");
        s.nights = tag.getInt("nights");
        s.trust = tag.getInt("trust");
        s.totalNights = tag.getInt("totalNights");
        s.playTicks = tag.getInt("playTicks");
        s.nightsPerEpisode = tag.getInt("perEpisode");
        s.houseEdits = tag.getBoolean("houseEdits");
        s.jumpscares = !tag.contains("jumpscares") || tag.getBoolean("jumpscares");
        if (tag.contains("base")) s.base = BlockPos.of(tag.getLong("base"));
        if (tag.contains("room")) s.room = BlockPos.of(tag.getLong("room"));
        if (tag.contains("village")) s.village = BlockPos.of(tag.getLong("village"));
        for (Tag t : tag.getList("flags", Tag.TAG_STRING)) s.flags.add(t.getAsString());
        for (Tag t : tag.getList("log", Tag.TAG_STRING)) s.log.add(t.getAsString());
        for (Tag t : tag.getList("heard", Tag.TAG_STRING)) s.heard.add(t.getAsString());
        return s;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putInt("episode", episode);
        tag.putInt("nights", nights);
        tag.putInt("trust", trust);
        tag.putInt("totalNights", totalNights);
        tag.putInt("playTicks", playTicks);
        tag.putInt("perEpisode", nightsPerEpisode);
        tag.putBoolean("houseEdits", houseEdits);
        tag.putBoolean("jumpscares", jumpscares);
        if (base != null) tag.putLong("base", base.asLong());
        if (room != null) tag.putLong("room", room.asLong());
        if (village != null) tag.putLong("village", village.asLong());
        ListTag f = new ListTag();
        flags.forEach(v -> f.add(StringTag.valueOf(v)));
        tag.put("flags", f);
        ListTag l = new ListTag();
        log.forEach(v -> l.add(StringTag.valueOf(v)));
        tag.put("log", l);
        ListTag h = new ListTag();
        heard.forEach(v -> h.add(StringTag.valueOf(v)));
        tag.put("heard", h);
        return tag;
    }
}
