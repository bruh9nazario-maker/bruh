package com.stillhere;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.ServerChatEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerSleepInBedEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.SleepFinishedTimeEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.*;

/** Runs the story on the server. */
public class Director {
    private static final Random RANDOM = new Random();
    private static final List<Task> TASKS = new ArrayList<>();
    private static MinecraftServer server;
    private static FriendEntity friend, hunter;
    private static BlockPos lure;
    private static int reactTicks;
    private static int quietTicks, nextEvent = 2400;

    private static class Task {
        int ticks;
        final Runnable action;
        Task(int ticks, Runnable action) { this.ticks = ticks; this.action = action; }
    }

    private static void later(int ticks, Runnable action) {
        TASKS.add(new Task(ticks, action));
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        TASKS.clear();
        friend = null;
        hunter = null;
        lure = null;
        reactTicks = 0;
        server = null;
        quietTicks = 0;
        nextEvent = 2400;
    }

    // ---------- main loop ----------

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        server = e.getServer();
        List<ServerPlayer> players = overworldPlayers();
        if (players.isEmpty()) return;

        List<Task> due = new ArrayList<>();
        for (Task t : TASKS) if (--t.ticks <= 0) due.add(t);
        TASKS.removeAll(due);
        due.forEach(t -> t.action.run());

        if (lure != null) {
            for (ServerPlayer p : players) {
                if (lure != null && p.blockPosition().closerThan(lure, 4)) {
                    lure = null;
                    hunt(p);
                }
            }
        }

        Story s = Story.get(server);
        s.playTicks++;
        s.setDirty();
        if (quietTicks > 0) quietTicks--;
        if (reactTicks > 0) reactTicks--;
        if (server.overworld().getDayTime() % 24000 == 12600) {
            react(s.episode < 4 ? pick("getting dark. we should sleep", "bed time? I don't want to fight creepers")
                    : pick("don't stay up", "it likes the night"));
        }
        ServerPlayer player = players.get(RANDOM.nextInt(players.size()));

        if (s.episode == 1 && s.playTicks > 2400 && s.once("joined")) join(true);

        if (s.has("joined") && !s.has("gone") && (friend == null || friend.isRemoved())
                && s.playTicks % 100 == 0) spawnFriend(player);

        if (s.episode == 3 && s.room != null && s.has("gone")) {
            for (ServerPlayer p : players) {
                if (p.blockPosition().closerThan(s.room, 4) && s.once("downstairs")) {
                    later(100, () -> {
                        s.flags.remove("gone");
                        join(false);
                        say("Did you go downstairs?", 60);
                        say("Forget about it. Let's go mining.", 260);
                    });
                }
            }
        }

        if (s.episode >= 5 && s.village != null && friend != null) {
            boolean near = friend.blockPosition().closerThan(s.village, 14)
                    || player.blockPosition().closerThan(s.village, 10);
            if (near && s.once("refused")) {
                friend.mode = FriendEntity.Mode.STAY;
                say("I'm not going in there.", 20);
            }
        }

        if (s.episode == 6 && s.village != null && player.blockPosition().closerThan(s.village.below(13), 7)
                && s.once("finale")) finale(player);

        if (s.episode >= 3 && s.playTicks % 2600 == 0) sound(player, StillHere.DRONE.get(), 0.8F);

        if (s.has("joined") && --nextEvent <= 0) {
            nextEvent = 2400 + RANDOM.nextInt(3600);
            randomEvent(s, player);
        }
    }

    private static void randomEvent(Story s, ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        if (hunter != null && !hunter.isRemoved()) return;
        if (s.episode >= 4 && level.isNight() && RANDOM.nextInt(3) == 0) {
            mimic(player);
            return;
        }
        if (s.episode >= 4 && RANDOM.nextInt(3) == 0) {
            callName(player);
            return;
        }
        if (s.episode >= 3 && RANDOM.nextInt(6) == 0) {
            otherYou(player);
            return;
        }
        if (s.episode >= 3 && RANDOM.nextInt(7) == 0) glitch(player);
        if (s.episode >= 2 && RANDOM.nextInt(8) == 0) sound(player, StillHere.MUSICBOX.get(), 0.4F);
        switch (s.episode) {
            case 1 -> {
                if (!s.has("seen")) watcher(player);
            }
            case 2 -> {
                int r = RANDOM.nextInt(5);
                if (r == 0) quietTicks = 3600;
                else if (r == 1) stare(player.blockPosition().offset(30, 0, -30), 200);
                else if (r == 2) stillHereSign(player);
                else if (r == 3) caveTorch(player);
                else watcher(player);
            }
            case 3 -> {
                if (!s.has("gone")) stare(player.blockPosition().offset(-25, 0, 10), 200);
            }
            case 4 -> {
                String[] lines = {"You're not supposed to be here yet.", "Why did you come back?",
                        "Don't look behind the house.", "I remember the other world.",
                        "Do you hear the blocks?"};
                // Sometimes it is something you said, word for word.
                String line = !s.heard.isEmpty() && RANDOM.nextBoolean()
                        ? s.heard.get(RANDOM.nextInt(s.heard.size()))
                        : lines[RANDOM.nextInt(lines.length)];
                say(line, 1);
                stare(s.base != null ? s.base.north(20) : player.blockPosition().north(20), 900);
                if (RANDOM.nextBoolean()) {
                    level.playSound(null, player.blockPosition().relative(player.getDirection().getOpposite(), 6),
                            SoundEvents.STONE_BREAK, SoundSource.BLOCKS, 1F, 0.6F);
                }
            }
            default -> watcher(player);
        }
    }

    // ---------- friend ----------

    private static List<ServerPlayer> overworldPlayers() {
        return new ArrayList<>(server.overworld().players());
    }

    private static void broadcast(Component c) {
        server.getPlayerList().broadcastSystemMessage(c, false);
    }

    private static void join(boolean greet) {
        Story s = Story.get(server);
        List<ServerPlayer> players = overworldPlayers();
        if (players.isEmpty()) return;
        broadcast(Component.translatable("multiplayer.player.joined", s.friendName)
                .withStyle(ChatFormatting.YELLOW));
        spawnFriend(players.get(0));
        if (greet) {
            title(1);
            say("hey", 60);
            say("is it ok if I play with you?", 120);
        }
    }

    private static final String[] TITLES = {"A New Friend", "Something in the Distance",
            "The First Lie", "He Isn't Acting Normal", "The World Is Wrong", "Stay or Leave"};

    private static void title(int episode) {
        for (ServerPlayer p : overworldPlayers()) {
            p.connection.send(new ClientboundSetTitlesAnimationPacket(20, 70, 30));
            p.connection.send(new ClientboundSetSubtitleTextPacket(
                    Component.literal(TITLES[episode - 1]).withStyle(ChatFormatting.GRAY)));
            p.connection.send(new ClientboundSetTitleTextPacket(Component.literal("Episode " + episode)));
        }
    }

    private static void sound(ServerPlayer p, SoundEvent sound, float volume) {
        BlockPos behind = p.blockPosition().relative(p.getDirection().getOpposite(), 4);
        p.serverLevel().playSound(null, behind, sound, SoundSource.AMBIENT, volume, 1F);
    }

    private static void leave() {
        Story s = Story.get(server);
        if (friend != null) friend.discard();
        friend = null;
        broadcast(Component.translatable("multiplayer.player.left", s.friendName)
                .withStyle(ChatFormatting.YELLOW));
    }

    private static void spawnFriend(ServerPlayer player) {
        if (friend != null && !friend.isRemoved()) return;
        friend = create(player.serverLevel(), player.blockPosition().relative(player.getDirection().getOpposite(), 3), false);
    }

    private static FriendEntity create(ServerLevel level, BlockPos pos, boolean watcher) {
        FriendEntity f = StillHere.FRIEND.get().create(level);
        if (f == null) return null;
        BlockPos p = pos;
        // Step up out of walls.
        for (int i = 0; i < 6 && !level.getBlockState(p).getCollisionShape(level, p).isEmpty(); i++) p = p.above();
        f.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 0, 0);
        f.setWatcher(watcher);
        f.setStage(Story.get(server).episode);
        f.setCustomName(Component.literal(Story.get(server).friendName));
        f.setCustomNameVisible(!watcher);
        level.addFreshEntity(f);
        return f;
    }

    private static String pick(String... lines) {
        return lines[RANDOM.nextInt(lines.length)];
    }

    /** An unprompted remark, never too often. */
    private static void react(String line) {
        if (server == null || reactTicks > 0) return;
        Story s = Story.get(server);
        if (!s.has("joined") || s.has("gone") || friend == null) return;
        reactTicks = 600;
        say(line, 40);
    }

    private static void say(String text, int delay) {
        if (delay >= 30) {
            later(delay - 25, () -> {
                Story s = Story.get(server);
                if (s.has("gone")) return;
                for (ServerPlayer p : overworldPlayers()) {
                    p.displayClientMessage(Component.literal(s.friendName + " is typing...")
                            .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), true);
                }
            });
        }
        later(Math.max(1, delay), () -> {
            Story s = Story.get(server);
            if (!s.has("gone")) broadcast(Component.literal("<" + s.friendName + "> " + text));
        });
    }

    private static void stare(BlockPos at, int duration) {
        if (friend == null) return;
        FriendEntity f = friend;
        f.stareAt = at;
        f.mode = FriendEntity.Mode.STARE;
        later(duration, () -> f.mode = FriendEntity.Mode.FOLLOW);
    }

    static void onFriendHit() {
        if (server == null) return;
        Story story = Story.get(server);
        story.trust--;
        story.setDirty();
        if (story.once("hit")) {
            say("ow", 10);
            say("don't do that. it remembers", 80);
        }
    }

    /** Right-clicking him: hand him something, or just check in. */
    static void onInteract(ServerPlayer player, ItemStack held) {
        server = player.getServer();
        if (reactTicks > 0) return;
        reactTicks = 60;
        Story s = Story.get(server);
        boolean odd = s.episode >= 4;
        if (friend != null) friend.wave();
        String line;
        if (held.isEdible()) {
            line = odd ? pick("I can't taste it", "keep it. you'll need to run")
                    : pick("oh nice, thanks", "you're the best");
            if (!player.getAbilities().instabuild) held.shrink(1);
            s.trust++;
            s.setDirty();
        } else if (held.is(Items.DIAMOND)) {
            line = odd ? "that won't help down there" : "no way. where did you find that??";
        } else if (held.is(net.minecraft.tags.ItemTags.BEDS)) {
            line = odd ? "two beds. always two" : "for me? haha";
        } else if (held.is(net.minecraft.tags.ItemTags.SWORDS)) {
            line = odd ? "you can't hurt it" : "whoa careful with that";
        } else {
            line = odd ? pick("you're still you, right?", "stop checking on me", "did you hear it too?")
                    : pick("what's up", "what are we building next?", "this world is really nice");
        }
        say(line, 30);
    }

    @SubscribeEvent
    public static void hurt(net.minecraftforge.event.entity.living.LivingHurtEvent e) {
        if (server == null || !(e.getEntity() instanceof ServerPlayer p) || p.getHealth() > 10) return;
        react(Story.get(server).episode < 4 ? pick("careful!", "eat something, you're low")
                : pick("don't die here", "not yet"));
    }

    @SubscribeEvent
    public static void respawned(net.minecraftforge.event.entity.player.PlayerEvent.PlayerRespawnEvent e) {
        if (server == null) return;
        react(Story.get(server).episode < 4 ? "rip. want me to help get your stuff?" : "you always come back");
    }

    // ---------- scares ----------

    private static void watcher(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        if (!level.canSeeSky(player.blockPosition().above())) return;
        double yaw = Math.toRadians(player.getYRot() + (RANDOM.nextBoolean() ? 35 : -35));
        int x = (int) Math.floor(player.getX() - Math.sin(yaw) * 26);
        int z = (int) Math.floor(player.getZ() + Math.cos(yaw) * 26);
        create(level, Builder.ground(level, x, z), true);
        sound(player, StillHere.WHISPER.get(), 0.5F);
        Story.get(server).once("seen");
    }

    private static void stillHereSign(ServerPlayer player) {
        BlockPos site = Builder.findSite(player.serverLevel(), player.blockPosition(), 12, 0);
        if (site != null) Builder.sign(player.serverLevel(), site, "", "STILL HERE");
    }

    private static void caveTorch(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        if (level.canSeeSky(player.blockPosition())) return;
        for (int i = 0; i < 80; i++) {
            BlockPos p = player.blockPosition().offset(RANDOM.nextInt(25) - 12,
                    RANDOM.nextInt(7) - 3, RANDOM.nextInt(25) - 12);
            if (p.closerThan(player.blockPosition(), 6)) continue;
            if (level.isEmptyBlock(p) && level.getBrightness(LightLayer.BLOCK, p) == 0
                    && Blocks.TORCH.defaultBlockState().canSurvive(level, p)) {
                level.setBlock(p, Blocks.TORCH.defaultBlockState(), 3);
                return;
            }
        }
    }

    /** "If I say your name, do not turn around." */
    private static void callName(ServerPlayer player) {
        Story s = Story.get(server);
        if (!s.jumpscares) return;
        if (s.once("rule")) {
            say("new rule", 10);
            say("if I say your name, don't turn around", 60);
        }
        sound(player, StillHere.MUSICBOX.get(), 1F);
        later(160, () -> {
            if (player.isRemoved() || player.isSleeping()) return;
            say(player.getGameProfile().getName() + ".", 1);
            later(20, () -> {
                BlockPos behind = player.blockPosition().relative(player.getDirection().getOpposite(), 6);
                FriendEntity clown = create(player.serverLevel(), behind, true);
                if (clown != null) clown.lurk(player);
            });
        });
    }

    /** Something calls you using his name. Then he tells you he heard it as well. */
    private static void mimic(ServerPlayer player) {
        Story s = Story.get(server);
        if (!s.jumpscares || lure != null) return;
        ServerLevel level = player.serverLevel();
        double a = RANDOM.nextDouble() * Math.PI * 2;
        BlockPos spot = Builder.ground(level, player.getBlockX() + (int) (Math.cos(a) * 18),
                player.getBlockZ() + (int) (Math.sin(a) * 18));
        lure = spot;
        level.playSound(null, spot, StillHere.KNOCK.get(), SoundSource.AMBIENT, 2F, 1F);
        say("come here. I found something", 20);
        say("wait.", 140);
        say("I heard it too.", 180);
        say("that wasn't me. don't go.", 240);
        later(900, () -> {
            if (spot.equals(lure)) lure = null;
        });
    }

    private static void hunt(ServerPlayer player) {
        Story s = Story.get(server);
        if (!s.jumpscares || (hunter != null && !hunter.isRemoved())) return;
        ServerLevel level = player.serverLevel();
        BlockPos behind = player.blockPosition().relative(player.getDirection().getOpposite(), 20);
        boolean open = level.canSeeSky(player.blockPosition().above());
        BlockPos at = open ? Builder.ground(level, behind.getX(), behind.getZ())
                : player.blockPosition().relative(player.getDirection().getOpposite(), 6);
        hunter = create(level, at, true);
        if (hunter == null) return;
        hunter.hunt(player, s.houseEdits);
        sound(player, StillHere.WHISPER.get(), 1F);
        say("it heard you", 30);
        say("get to bed. sleep is the only way", 100);
    }

    private static void otherYou(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        if (!level.canSeeSky(player.blockPosition().above())) return;
        BlockPos ahead = player.blockPosition().relative(player.getDirection(), 22);
        FriendEntity you = create(level, Builder.ground(level, ahead.getX(), ahead.getZ()), true);
        if (you == null) return;
        String name = player.getGameProfile().getName();
        you.setWearsYou(true);
        you.setCustomName(Component.literal(name));
        you.setCustomNameVisible(true);
        you.mirror(player);
        say("there's two of you", 60);
    }

    private static void glitch(ServerPlayer player) {
        if (!Story.get(server).jumpscares) return;
        sound(player, StillHere.GLITCH.get(), 1F);
    }

    @SubscribeEvent
    public static void loggedIn(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent e) {
        server = e.getEntity().getServer();
        if (server == null) return;
        Story s = Story.get(server);
        if (s.has("joined") && s.episode >= 2) {
            say(s.episode < 4 ? "oh, you're back" : "you left. I stayed here.", 160);
        }
    }

    // ---------- episodes ----------

    private static void startEpisode(int n) {
        Story s = Story.get(server);
        s.episode = n;
        s.nights = 0;
        s.flags.remove("gone");
        s.setDirty();
        nextEvent = 1200;
        if (friend != null) friend.setStage(n);
        List<ServerPlayer> players = overworldPlayers();
        if (players.isEmpty()) return;
        title(n);
        ServerPlayer player = players.get(0);
        ServerLevel level = player.serverLevel();
        BlockPos base = s.base != null ? s.base : player.blockPosition();
        s.base = base;
        if (n > 1 && s.once("joined")) join(false);

        if (n == 2 && !s.has("house")) {
            BlockPos site = Builder.findSite(level, base, 18, 3);
            if (site != null && s.once("house")) {
                Builder.house(level, site, base);
                say("built myself a house next to yours. hope thats ok", 200);
            }
        }
        if (n == 3) {
            // The dirt hut is the discovery that closes episode 2.
            BlockPos site = Builder.findSite(level, base, 12, 2);
            if (site != null && s.once("dirt")) Builder.dirtShelter(level, site);
            if (s.houseEdits) {
                leave();
                s.flags.add("gone");
                s.room = Builder.secretRoom(level, base, players, s.log);
            }
        }
        if (n == 5 && s.village == null) {
            BlockPos v = Builder.findSite(level, base, 130, 1);
            if (v == null) v = Builder.ground(level, base.getX() + 130, base.getZ());
            Builder.village(level, v, player.getGameProfile().getName(), level.getSharedSpawnPos(), base);
            s.village = v;
            say("there's something out at " + v.getX() + " " + v.getZ(), 300);
            say("you should see it. I can't explain", 380);
        }
        if (n == 6) {
            say("you've seen the tower", 100);
            say("go to the bottom of it. then I'll tell you", 200);
        }
    }

    private static void finale(ServerPlayer player) {
        say("I played here before you.", 40);
        say("someone joined my world. he was nice. he helped me build", 140);
        say("then he asked if I'd stay.", 260);
        say("it needs one of us in here. it's been wearing me so you'd like it", 380);
        say("so. stay, or leave?", 520);
        later(530, () -> broadcast(choice("stay").append("   ").append(choice("leave"))));
        later(520, () -> Story.get(server).once("choice"));
    }

    /** Clicking fills the chat box; the player still has to press Enter. */
    private static net.minecraft.network.chat.MutableComponent choice(String word) {
        return Component.literal("[" + word.toUpperCase(Locale.ROOT) + "]").withStyle(style -> style
                .withColor(ChatFormatting.RED)
                .withClickEvent(new net.minecraft.network.chat.ClickEvent(
                        net.minecraft.network.chat.ClickEvent.Action.SUGGEST_COMMAND, word)));
    }

    private static void ending(ServerPlayer player, boolean stay) {
        Story s = Story.get(server);
        if (!s.once("ended")) return;
        // Be kind to him for long enough and there is a way out.
        if (!stay && s.trust >= 5) {
            say("you were kind to me.", 40);
            say("go. I'll hold the door.", 140);
            later(300, () -> {
                leave();
                s.flags.add("gone");
                if (s.base != null) {
                    BlockPos site = Builder.findSite(player.serverLevel(), s.base, 6, 0);
                    if (site != null) Builder.sign(player.serverLevel(), site, "", "THANK YOU");
                }
            });
            return;
        }
        if (stay) {
            say("thank you", 40);
            say("I don't remember where I live", 120);
        } else {
            say("ok. go. don't sleep here again", 40);
            say("it's ok. I'm used to it", 140);
        }
        String name = player.getGameProfile().getName();
        later(240, () -> {
            leave();
            s.flags.add("gone");
        });
        later(600, () -> broadcast(Component.translatable("multiplayer.player.joined", name)
                .withStyle(ChatFormatting.YELLOW)));
        later(700, () -> broadcast(Component.literal("<" + name + "> " +
                (stay ? "is it ok if I play with you?" : "why did you leave?"))));
        // Turn around.
        later(760, () -> {
            ServerLevel level = player.serverLevel();
            BlockPos behind = player.blockPosition().relative(player.getDirection().getOpposite(), 18);
            FriendEntity you = create(level, Builder.ground(level, behind.getX(), behind.getZ()), true);
            if (you == null) return;
            you.setWearsYou(true);
            you.setCustomName(Component.literal(name));
            you.setCustomNameVisible(true);
            sound(player, StillHere.WHISPER.get(), 1F);
        });
        if (s.base != null) later(720, () -> {
            BlockPos site = Builder.findSite(player.serverLevel(), s.base, 6, 0);
            if (site != null) Builder.sign(player.serverLevel(), site, "", stay ? "STILL HERE" : "COME BACK");
        });
    }

    // ---------- world events ----------

    @SubscribeEvent
    public static void slept(SleepFinishedTimeEvent e) {
        if (!(e.getLevel() instanceof ServerLevel level) || level != level.getServer().overworld()) return;
        server = level.getServer();
        Story s = Story.get(server);
        for (ServerPlayer p : level.players()) {
            if (s.base == null && p.isSleeping()) p.getSleepingPos().ifPresent(pos -> s.base = pos.immutable());
        }
        s.remember("you slept. you always sleep.");
        s.totalNights++;
        s.nights++;
        s.setDirty();
        if (s.episode < 6 && s.nights >= s.nightsPerEpisode && s.has("joined")) {
            int next = s.episode + 1;
            later(100, () -> startEpisode(next));
        }
    }

    @SubscribeEvent
    public static void gotIntoBed(PlayerSleepInBedEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer player) || server == null) return;
        Story s = Story.get(server);
        if (s.episode != 4 || s.has("bedvisit")) return;
        later(60, () -> {
            if (!player.isSleeping() || friend == null) return;
            BlockPos head = player.getSleepingPos().orElse(player.blockPosition());
            BlockState bed = player.serverLevel().getBlockState(head);
            if (!(bed.getBlock() instanceof BedBlock) || !s.once("bedvisit")) return;
            Direction facing = bed.getValue(BedBlock.FACING);
            BlockPos foot = head.relative(facing.getOpposite(), 2);
            player.stopSleepInBed(true, true);
            friend.mode = FriendEntity.Mode.STAY;
            friend.teleportTo(foot.getX() + 0.5, foot.getY(), foot.getZ() + 0.5);
            friend.face(player.position());
            sound(player, StillHere.KNOCK.get(), 1F);
            say("Go back to sleep.", 120);
            later(400, () -> {
                if (friend != null) friend.mode = FriendEntity.Mode.FOLLOW;
            });
        });
    }

    @SubscribeEvent
    public static void broke(BlockEvent.BreakEvent e) {
        if (server == null || !(e.getPlayer() instanceof ServerPlayer player)) return;
        Story s = Story.get(server);
        BlockState state = e.getState();
        if (hunter != null && !hunter.isRemoved()) hunter.hear(player, e.getPos());
        if (state.is(BlockTags.LOGS)) s.remember("you cut down a tree.");
        else if (state.is(BlockTags.DIAMOND_ORES)) s.remember("you found diamonds. you smiled.");
        else if (state.is(BlockTags.IRON_ORES)) s.remember("you mined iron.");

        // In the early episodes he is a helpful friend.
        if (s.episode <= 2 && friend != null && friend.distanceTo(player) < 8 && RANDOM.nextInt(20) == 0) {
            friend.wave();
            friend.spawnAtLocation(new ItemStack(RANDOM.nextBoolean() ? Items.BREAD : Items.TORCH, 3));
            say("here, take these", 10);
        }
    }

    // ---------- chat ----------

    private static boolean word(String text, String... words) {
        for (String w : words) if (text.matches("(?s).*\\b" + w + "\\b.*")) return true;
        return false;
    }

    @SubscribeEvent
    public static void chat(ServerChatEvent e) {
        server = e.getPlayer().getServer();
        Story s = Story.get(server);
        if (!s.has("joined") || s.has("gone")) return;
        String t = e.getRawText().toLowerCase(Locale.ROOT);
        if (s.episode <= 3 && t.length() >= 5 && t.length() <= 60) s.hear(e.getRawText());

        if (s.has("choice") && !s.has("ended")) {
            if (word(t, "stay")) { ending(e.getPlayer(), true); return; }
            if (word(t, "leave")) { ending(e.getPlayer(), false); return; }
        }
        if (friend != null && word(t, "follow", "come")) {
            friend.mode = FriendEntity.Mode.FOLLOW;
            say("coming", 30);
            return;
        }
        if (friend != null && word(t, "stay", "wait")) {
            friend.mode = FriendEntity.Mode.STAY;
            say("ok", 30);
            return;
        }
        if (quietTicks > 0) return;

        String reply = null;
        boolean odd = s.episode >= 4;
        if (word(t, "clown", "face"))
            reply = odd ? "don't call it that" : "what clown??";
        else if (word(t, "scared", "creepy", "weird", "wrong"))
            reply = odd ? "it's worse if you're scared" : pick("it's just a game lol", "you're being weird");
        else if (word(t, "diamond", "diamonds", "iron"))
            reply = odd ? "leave it" : pick("lets get some", "I'm so bad at finding those");
        else if (word(t, "food", "hungry"))
            reply = odd ? "I haven't eaten in a long time" : "we should start a farm";
        else if (word(t, "help"))
            reply = odd ? "I tried" : "sure, with what?";
        else if (word(t, "sign", "signs", "torch", "saw", "see", "behind", "trees"))
            reply = odd ? "don't look for him" : "What are you talking about?";
        else if (word(t, "downstairs", "room", "book", "chest"))
            reply = s.episode >= 3 ? "Forget about it." : "what room?";
        else if (word(t, "who", "name"))
            reply = odd ? "I used to know" : "just a guy lol. found your server";
        else if (word(t, "hi", "hello", "hey"))
            reply = odd ? "you came back" : "hey!";
        else if (word(t, "mine", "mining", "cave"))
            reply = odd ? "not down there" : "yeah let's go. you lead";
        else if (word(t, "build", "house", "farm"))
            reply = odd ? "what's the point" : "sure, I like building";
        else if (word(t, "sleep", "bed", "night"))
            reply = odd ? "you go. I don't" : "gn";
        else if (word(t, "ok", "okay", "yes", "sure"))
            reply = odd ? "..." : "cool";
        else if (RANDOM.nextInt(3) == 0)
            reply = odd ? "do you hear that" : "haha yeah";
        if (reply != null) say(reply, 30 + RANDOM.nextInt(50));
    }

    // ---------- commands (for recording) ----------

    private static int done(CommandSourceStack src, String text) {
        src.sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("stillhere").requires(c -> c.hasPermission(2))
            .then(Commands.literal("status").executes(c -> {
                Story s = Story.get(c.getSource().getServer());
                return done(c.getSource(), "Episode " + s.episode + ", nights " + s.nights + "/"
                        + s.nightsPerEpisode + ", base " + s.base + ", village " + s.village);
            }))
            .then(Commands.literal("base").executes(c -> {
                Story s = Story.get(c.getSource().getServer());
                s.base = BlockPos.containing(c.getSource().getPosition());
                s.setDirty();
                return done(c.getSource(), "Base set.");
            }))
            .then(Commands.literal("episode").then(Commands.argument("n", IntegerArgumentType.integer(1, 6))
                .executes(c -> {
                    server = c.getSource().getServer();
                    int n = IntegerArgumentType.getInteger(c, "n");
                    startEpisode(n);
                    return done(c.getSource(), "Episode " + n);
                })))
            .then(Commands.literal("nights").then(Commands.argument("n", IntegerArgumentType.integer(1, 20))
                .executes(c -> {
                    Story s = Story.get(c.getSource().getServer());
                    s.nightsPerEpisode = IntegerArgumentType.getInteger(c, "n");
                    s.setDirty();
                    return done(c.getSource(), "Nights per episode set.");
                })))
            .then(Commands.literal("houseedits").then(Commands.argument("on", BoolArgumentType.bool())
                .executes(c -> {
                    Story s = Story.get(c.getSource().getServer());
                    s.houseEdits = BoolArgumentType.getBool(c, "on");
                    s.setDirty();
                    return done(c.getSource(), "House edits: " + s.houseEdits);
                })))
            .then(Commands.literal("callname").executes(c -> {
                server = c.getSource().getServer();
                callName(c.getSource().getPlayerOrException());
                return done(c.getSource(), "...");
            }))
            .then(Commands.literal("jumpscares").then(Commands.argument("on", BoolArgumentType.bool())
                .executes(c -> {
                    Story s = Story.get(c.getSource().getServer());
                    s.jumpscares = BoolArgumentType.getBool(c, "on");
                    s.setDirty();
                    return done(c.getSource(), "Jumpscares: " + s.jumpscares);
                })))
            .then(Commands.literal("mimic").executes(c -> {
                server = c.getSource().getServer();
                mimic(c.getSource().getPlayerOrException());
                return done(c.getSource(), "...");
            }))
            .then(Commands.literal("hunt").executes(c -> {
                server = c.getSource().getServer();
                hunt(c.getSource().getPlayerOrException());
                return done(c.getSource(), "...");
            }))
            .then(Commands.literal("other").executes(c -> {
                server = c.getSource().getServer();
                otherYou(c.getSource().getPlayerOrException());
                return done(c.getSource(), "...");
            }))
            .then(Commands.literal("glitch").executes(c -> {
                server = c.getSource().getServer();
                glitch(c.getSource().getPlayerOrException());
                return done(c.getSource(), "...");
            }))
            .then(Commands.literal("scare").executes(c -> {
                server = c.getSource().getServer();
                watcher(c.getSource().getPlayerOrException());
                return done(c.getSource(), "...");
            })));
    }
}
