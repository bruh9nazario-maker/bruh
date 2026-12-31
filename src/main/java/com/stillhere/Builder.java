package com.stillhere;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.List;

public class Builder {
    private static void set(ServerLevel level, BlockPos pos, BlockState state) {
        // Never overwrite a chest, furnace or anything else holding data.
        if (level.getBlockEntity(pos) == null) level.setBlock(pos, state, 2);
    }

    private static void set(ServerLevel level, BlockPos pos, Block block) {
        set(level, pos, block.defaultBlockState());
    }

    public static BlockPos ground(ServerLevel level, int x, int z) {
        level.getChunk(x >> 4, z >> 4);
        return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
    }

    /** Finds untouched natural ground near the centre, so player builds are left alone. */
    public static BlockPos findSite(ServerLevel level, BlockPos center, int radius, int half) {
        for (int attempt = 0; attempt < 60; attempt++) {
            double angle = level.random.nextDouble() * Math.PI * 2;
            int x = center.getX() + (int) (Math.cos(angle) * radius);
            int z = center.getZ() + (int) (Math.sin(angle) * radius);
            BlockPos site = ground(level, x, z);
            if (Math.abs(site.getY() - center.getY()) <= 8 && isFree(level, site, half)) return site;
        }
        return null;
    }

    private static boolean isFree(ServerLevel level, BlockPos site, int half) {
        for (int dx = -half; dx <= half; dx++) {
            for (int dz = -half; dz <= half; dz++) {
                BlockState floor = level.getBlockState(site.offset(dx, -1, dz));
                if (!(floor.is(BlockTags.DIRT) || floor.is(BlockTags.SAND)
                        || floor.is(BlockTags.BASE_STONE_OVERWORLD))) return false;
                for (int dy = 0; dy < 4; dy++) {
                    BlockState s = level.getBlockState(site.offset(dx, dy, dz));
                    if (!s.canBeReplaced() && !s.is(BlockTags.LEAVES)) return false;
                }
            }
        }
        return true;
    }

    public static void sign(ServerLevel level, BlockPos pos, String... lines) {
        set(level, pos, Blocks.OAK_SIGN);
        if (level.getBlockEntity(pos) instanceof SignBlockEntity sign) {
            SignText text = sign.getFrontText();
            for (int i = 0; i < Math.min(4, lines.length); i++) {
                text = text.setMessage(i, Component.literal(lines[i]));
            }
            sign.setText(text, true);
            sign.setChanged();
            level.sendBlockUpdated(pos, sign.getBlockState(), sign.getBlockState(), 3);
        }
    }

    /** Hollow box. origin is the floor's centre. */
    private static void box(ServerLevel level, BlockPos origin, int half, int height, Block wall, Block floor) {
        for (int dx = -half; dx <= half; dx++) {
            for (int dz = -half; dz <= half; dz++) {
                for (int dy = 0; dy <= height; dy++) {
                    boolean edge = Math.abs(dx) == half || Math.abs(dz) == half;
                    Block b = dy == 0 ? floor : (dy == height || edge) ? wall : Blocks.AIR;
                    set(level, origin.offset(dx, dy, dz), b);
                }
            }
        }
    }

    private static void door(ServerLevel level, BlockPos pos, Direction facing) {
        BlockState d = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, facing);
        set(level, pos, d.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        set(level, pos.above(), d.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
    }

    private static void bed(ServerLevel level, BlockPos foot) {
        BlockState b = Blocks.WHITE_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
        set(level, foot, b.setValue(BedBlock.PART, BedPart.FOOT));
        set(level, foot.north(), b.setValue(BedBlock.PART, BedPart.HEAD));
    }

    /** A small house with one window that looks straight at the target. */
    public static void house(ServerLevel level, BlockPos site, BlockPos lookAt) {
        box(level, site.below(), 3, 4, Blocks.OAK_PLANKS, Blocks.COBBLESTONE);
        int dx = lookAt.getX() - site.getX(), dz = lookAt.getZ() - site.getZ();
        Direction toward = Math.abs(dx) > Math.abs(dz)
                ? (dx > 0 ? Direction.EAST : Direction.WEST)
                : (dz > 0 ? Direction.SOUTH : Direction.NORTH);
        set(level, site.relative(toward, 3).above(), Blocks.GLASS);
        door(level, site.relative(toward.getOpposite(), 3), toward);
        set(level, site, Blocks.TORCH);
    }

    public static void dirtShelter(ServerLevel level, BlockPos site) {
        box(level, site.below(), 2, 3, Blocks.DIRT, Blocks.DIRT);
        set(level, site.south(2), Blocks.AIR);
        set(level, site.south(2).above(), Blocks.AIR);
        sign(level, site, "HE DOESN'T", "KNOW YOU CAN", "SEE HIM.");
    }

    /** The room under the bed, with a hatch beside it. Returns the room's floor centre. */
    public static BlockPos secretRoom(ServerLevel level, BlockPos bed, List<ServerPlayer> players, List<String> log) {
        BlockPos floor = bed.below(6);
        box(level, floor, 3, 4, Blocks.STONE_BRICKS, Blocks.STONE_BRICKS);
        BlockPos hatch = bed.east(2).below();   // in the floor beside the bed
        for (int y = 1; y <= 4; y++) {
            BlockPos p = hatch.below(y);
            set(level, p.east(), Blocks.STONE_BRICKS);
            set(level, p, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.WEST));
        }
        set(level, hatch, Blocks.OAK_TRAPDOOR.defaultBlockState()
                .setValue(TrapDoorBlock.HALF, Half.TOP).setValue(TrapDoorBlock.FACING, Direction.WEST));
        set(level, floor.above().north(2).west(), Blocks.TORCH);

        BlockPos chestPos = floor.above().west(2);
        set(level, chestPos, Blocks.CHEST);
        if (level.getBlockEntity(chestPos) instanceof ChestBlockEntity chest) {
            chest.setItem(0, book(log));
            int slot = 1;
            for (ServerPlayer player : players) {
                for (int i = 0; i < player.getInventory().getContainerSize() && slot < 27; i++) {
                    ItemStack item = player.getInventory().getItem(i);
                    if (!item.isDamageableItem()) continue;
                    // Copies arrive nearly broken, so this is not an item duplication trick.
                    ItemStack copy = item.copy();
                    copy.setDamageValue(copy.getMaxDamage() - 1);
                    copy.setHoverName(Component.literal(player.getGameProfile().getName() + "'s (old)"));
                    chest.setItem(slot++, copy);
                }
            }
            if (slot < 27) chest.setItem(slot, new ItemStack(Items.ROTTEN_FLESH, 3));
        }
        return floor;
    }

    public static ItemStack book(List<String> entries) {
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        ListTag pages = new ListTag();
        for (int i = 0; i < entries.size(); i += 4) {
            String page = String.join("\n\n", entries.subList(i, Math.min(i + 4, entries.size())));
            pages.add(StringTag.valueOf(Component.Serializer.toJson(Component.literal(page))));
        }
        pages.add(StringTag.valueOf(Component.Serializer.toJson(Component.literal("\n\n\nHE ALWAYS COMES BACK."))));
        book.getOrCreateTag().putString("title", "notes");
        book.getOrCreateTag().putString("author", "?");
        book.getOrCreateTag().put("pages", pages);
        return book;
    }

    /** Copies the built blocks around the bed. Chests arrive empty and beds are left out. */
    private static void copyBuilding(ServerLevel level, BlockPos from, BlockPos to) {
        level.getChunk(from.getX() >> 4, from.getZ() >> 4);
        for (int dy = -1; dy <= 5; dy++) {
            for (int dx = -6; dx <= 6; dx++) {
                for (int dz = -6; dz <= 6; dz++) {
                    BlockState state = level.getBlockState(from.offset(dx, dy, dz));
                    if (state.canBeReplaced() || state.is(BlockTags.DIRT) || state.is(BlockTags.BEDS)
                            || state.is(BlockTags.LEAVES) || state.is(BlockTags.BASE_STONE_OVERWORLD)) continue;
                    BlockPos target = to.offset(dx, dy, dz);
                    if (level.getBlockState(target).canBeReplaced() || dy == -1) set(level, target, state);
                }
            }
        }
    }

    /** Tower, empty houses, sign room, tunnel and copies. v is the tower's floor centre. */
    public static void village(ServerLevel level, BlockPos v, String player, BlockPos spawn, BlockPos base) {
        // Houses: no beds, every door faces north.
        int[][] spots = {{-14, -10}, {14, -10}, {-14, 10}, {0, 18}};
        for (int[] s : spots) {
            BlockPos h = ground(level, v.getX() + s[0], v.getZ() + s[1]);
            box(level, h.below(), 3, 4, Blocks.OAK_PLANKS, Blocks.COBBLESTONE);
            door(level, h.north(3), Direction.NORTH);
        }
        // Copy of the friend's house, abandoned.
        BlockPos copy = ground(level, v.getX() + 14, v.getZ() + 10);
        house(level, copy, v);
        set(level, copy, Blocks.COBWEB);
        // Two beds.
        BlockPos two = ground(level, v.getX(), v.getZ() - 18);
        box(level, two.below(), 3, 4, Blocks.OAK_PLANKS, Blocks.OAK_PLANKS);
        door(level, two.north(3), Direction.NORTH);
        bed(level, two.west());
        bed(level, two.east());
        // Replica of the spawn area.
        BlockPos rep = ground(level, v.getX() - 26, v.getZ());
        for (int dx = -3; dx <= 3; dx++)
            for (int dz = -3; dz <= 3; dz++) set(level, rep.offset(dx, -1, dz), Blocks.GRASS_BLOCK);
        sign(level, rep, "SPAWN", spawn.getX() + " " + spawn.getZ(), "(you were here", "first)");

        // A dead cornfield you have to walk through, with two scarecrows.
        BlockState corn = com.stillhere.StillHere.CORN.get().defaultBlockState();
        for (int dx = -40; dx <= 40; dx++) {
            for (int dz = -40; dz <= 40; dz++) {
                int r = dx * dx + dz * dz;
                if (r < 24 * 24 || r > 40 * 40 || Math.abs(dx) < 2 || level.random.nextInt(5) == 0) continue;
                BlockPos p = ground(level, v.getX() + dx, v.getZ() + dz);
                if (!level.getBlockState(p.below()).is(Blocks.GRASS_BLOCK) || !level.isEmptyBlock(p)
                        || !level.isEmptyBlock(p.above())) continue;
                set(level, p, corn.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER));
                set(level, p.above(), corn.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER));
            }
        }
        for (int side : new int[]{-30, 30}) {
            BlockPos s = ground(level, v.getX() + side, v.getZ() + 8);
            set(level, s, Blocks.OAK_FENCE);
            set(level, s.above(), Blocks.OAK_FENCE);
            set(level, s.above(2), Blocks.HAY_BLOCK);
            set(level, s.above(2).east(), Blocks.OAK_FENCE);
            set(level, s.above(2).west(), Blocks.OAK_FENCE);
            set(level, s.above(3), Blocks.CARVED_PUMPKIN);
        }

        // Your own house, as it is now.
        copyBuilding(level, base, ground(level, v.getX(), v.getZ() + 34));

        // Tower.
        box(level, v.below(), 4, 14, Blocks.STONE_BRICKS, Blocks.DARK_OAK_PLANKS);
        for (int y = 0; y < 14; y++)
            for (int[] c : new int[][]{{-4, -4}, {4, -4}, {-4, 4}, {4, 4}})
                set(level, v.offset(c[0], y, c[1]), Blocks.DARK_OAK_LOG);
        door(level, v.north(4), Direction.NORTH);
        sign(level, v.offset(-2, 0, 2), player, "Day -3");
        sign(level, v.offset(0, 0, 2), player, "Day -1");
        sign(level, v.offset(2, 0, 2), player, "Day " + 0, "came back");

        // Sign room deep below, reached by a ladder inside the tower.
        BlockPos deep = v.below(14);
        box(level, deep, 7, 4, Blocks.DEEPSLATE_BRICKS, Blocks.DEEPSLATE_BRICKS);
        String[] words = {"STILL HERE", "COME BACK", "I REMEMBER", player, "DON'T SLEEP"};
        for (int dx = -6; dx <= 6; dx++)
            for (int dz = -6; dz <= 6; dz++)
                if (!(dz == 1 && (dx == 2 || dx == 3)) && !(dx == 0 && dz == 0))
                    sign(level, deep.offset(dx, 1, dz), words[Math.floorMod(dx * 3 + dz, words.length)]);
        for (int y = -13; y <= -1; y++) {
            set(level, v.offset(3, y, 1), Blocks.STONE_BRICKS);
            set(level, v.offset(2, y, 1), Blocks.LADDER.defaultBlockState()
                    .setValue(LadderBlock.FACING, Direction.WEST));
        }
        set(level, v.offset(2, 0, 1), Blocks.AIR);
        set(level, deep.offset(0, 1, 0), Blocks.SOUL_LANTERN);

        // Tunnel heading back under your base.
        int dx = Integer.signum(base.getX() - v.getX()), dz = dx == 0 ? 1 : 0;
        for (int i = 7; i < 60; i++) {
            BlockPos t = deep.offset(dx * i, 0, dz * i);
            set(level, t, Blocks.DEEPSLATE_BRICKS);
            set(level, t.above(), Blocks.AIR);
            set(level, t.above(2), Blocks.AIR);
            set(level, t.above(3), Blocks.DEEPSLATE_BRICKS);
            if (i % 12 == 0) set(level, t.above(), Blocks.REDSTONE_TORCH);
        }
    }
}
