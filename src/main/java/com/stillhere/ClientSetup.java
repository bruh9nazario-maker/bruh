package com.stillhere;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.EyesLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = StillHere.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public class ClientSetup {
    private static float dread;
    static float threat;
    static long glitchUntil;
    static float fog;
    private static long seenHunter;
    private static long scareUntil;
    private static int lastScare = -1;

    private static ResourceLocation texture(String path) {
        return new ResourceLocation(StillHere.MODID, "textures/" + path + ".png");
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(StillHere.FRIEND.get(), FriendRenderer::new);
    }

    /** Darkness and grain creep in from the edges when something is near. */
    @SubscribeEvent
    public static void overlays(RegisterGuiOverlaysEvent event) {
        event.registerAboveAll("dread", (gui, graphics, partialTick, width, height) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null) return;
            float target = 0, mist = 0;
            if (System.currentTimeMillis() - seenHunter > 200) threat = 0;
            else threat *= 0.98F;
            for (Entity e : mc.level.entitiesForRendering()) {
                if (!(e instanceof FriendEntity f)) continue;
                float d = f.distanceTo(mc.player);
                if (f.isHunting()) mist = 1F;
                else if (f.isClown()) mist = Math.max(mist, 0.7F);
                else if (!f.isWatcher() && f.stage() >= 5) mist = Math.max(mist, 0.45F);
                if (f.isHunting() && d < 24) {
                    float pulse = 0.75F + 0.25F * Mth.sin(System.currentTimeMillis() / 120F);
                    target = Math.max(target, Mth.clamp((28 - d) / 22F, 0, 0.9F) * pulse);
                    threat = Math.max(threat, Mth.clamp((14 - d) / 12F, 0, 1));
                    seenHunter = System.currentTimeMillis();
                }
                if (f.isRushing() && d < 3 && f.getId() != lastScare) {
                    lastScare = f.getId();
                    scareUntil = System.currentTimeMillis() + 650;
                }
                if (f.isWatcher()) target = Math.max(target, Mth.clamp((44 - d) / 26F, 0, 0.85F));
                else if (f.stage() >= 4 && d < 5) target = Math.max(target, 0.6F);
            }
            if (System.currentTimeMillis() < scareUntil) {
                // lunges closer the longer it is on screen
                float progress = 1F - (scareUntil - System.currentTimeMillis()) / 650F;
                int size = (int) (Math.max(width, height) * (0.85F + progress * 0.6F));
                int shake = (int) (System.currentTimeMillis() / 40 % 3) * 4 - 4;
                graphics.fill(0, 0, width, height, 0xFF000000);
                graphics.blit(texture("gui/scare"), (width - size) / 2 + shake, (height - size) / 2,
                        0, 0, size, size, size, size);
                return;
            }
            if (System.currentTimeMillis() < glitchUntil) {
                java.util.Random r = new java.util.Random(System.currentTimeMillis() / 70);
                int[] colors = {0xAA000000, 0x88B00020, 0x6600A0A0, 0x55FFFFFF};
                for (int i = 0; i < 28; i++) {
                    int x = r.nextInt(Math.max(1, width)), y = r.nextInt(Math.max(1, height));
                    graphics.fill(x - r.nextInt(120), y, x + r.nextInt(160), y + 1 + r.nextInt(12), colors[r.nextInt(4)]);
                }
                graphics.drawCenteredString(mc.font, "I REMEMBER EVERYTHING, " + mc.player.getName().getString(),
                        width / 2 + r.nextInt(7) - 3, height / 2 - 20, 0xFFFFFF);
            }
            fog += (mist - fog) * 0.01F;
            dread += (target - dread) * 0.03F;
            if (dread < 0.02F) return;
            RenderSystem.enableBlend();
            graphics.setColor(1, 1, 1, dread);
            graphics.blit(texture("gui/dread"), 0, 0, 0, 0, width, height, width, height);
            graphics.setColor(1, 1, 1, 1);
            RenderSystem.disableBlend();
            if (dread > 0.45F) {          // tape static
                java.util.Random noise = new java.util.Random(System.currentTimeMillis() / 90);
                for (int i = 0; i < (int) (dread * 9); i++) {
                    int y = noise.nextInt(Math.max(1, height));
                    graphics.fill(0, y, width, y + 1 + noise.nextInt(2), 0x22FFFFFF);
                }
            }
        });
    }

    private static boolean looksClown(FriendEntity e) {
        return !e.wearsYou() && (e.isClown() || (!e.isWatcher() && e.stage() >= 6));
    }

    /** Real 3D geometry: nose, crooked hat, hanging hair and long claws. */
    private static class ClownLayer extends RenderLayer<FriendEntity, PlayerModel<FriendEntity>> {
        private final ModelPart root;

        ClownLayer(RenderLayerParent<FriendEntity, PlayerModel<FriendEntity>> parent) {
            super(parent);
            MeshDefinition mesh = new MeshDefinition();
            PartDefinition r = mesh.getRoot();
            r.addOrReplaceChild("head", CubeListBuilder.create()
                    .texOffs(0, 0).addBox(-1.5F, -4.5F, -6.5F, 3, 3, 3)
                    .texOffs(0, 0).addBox(-5F, -9.5F, -5F, 10, 2, 10)
                    .texOffs(0, 32).addBox(-5.5F, -7.5F, -2F, 1, 11, 6)
                    .texOffs(0, 32).addBox(4.5F, -7.5F, -2F, 1, 9, 6)
                    .texOffs(0, 32).addBox(-4F, -7.5F, 4F, 8, 10, 1), PartPose.ZERO);
            r.addOrReplaceChild("hat", CubeListBuilder.create()
                    .texOffs(0, 0).addBox(-3F, -4F, -3F, 6, 4, 6)
                    .texOffs(0, 0).addBox(-1.5F, -8F, -1.5F, 3, 4, 3),
                    PartPose.offsetAndRotation(0, -9.5F, 0, -0.2F, 0, 0.35F));
            for (String side : new String[]{"right", "left"}) {
                float x = side.equals("right") ? -3F : -1F;
                r.addOrReplaceChild(side, CubeListBuilder.create()
                        .texOffs(32, 32).addBox(x, 10F, -1.5F, 1, 6, 1)
                        .texOffs(32, 32).addBox(x + 1.5F, 10F, -0.5F, 1, 8, 1)
                        .texOffs(32, 32).addBox(x + 3F, 10F, 0.5F, 1, 5, 1), PartPose.ZERO);
            }
            root = LayerDefinition.create(mesh, 64, 64).bakeRoot();
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffer, int light, FriendEntity e, float swing,
                           float amount, float partial, float age, float yaw, float pitch) {
            if (!looksClown(e)) return;
            VertexConsumer out = buffer.getBuffer(RenderType.entityCutoutNoCull(texture("entity/clown_parts")));
            PlayerModel<FriendEntity> m = getParentModel();
            attach(pose, out, light, m.head, "head", "hat");
            attach(pose, out, light, m.rightArm, "right");
            attach(pose, out, light, m.leftArm, "left");
        }

        private void attach(PoseStack pose, VertexConsumer out, int light, ModelPart bone, String... parts) {
            pose.pushPose();
            bone.translateAndRotate(pose);
            for (String p : parts) root.getChild(p).render(pose, out, light, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
    }

    private static class Model extends PlayerModel<FriendEntity> {
        Model(EntityRendererProvider.Context ctx) {
            super(ctx.bakeLayer(ModelLayers.PLAYER), false);
        }

        @Override
        public void setupAnim(FriendEntity e, float swing, float amount, float age, float yaw, float pitch) {
            crouching = e.isCrouching();
            super.setupAnim(e, swing, amount, age, yaw, pitch);
            // From episode 4, his head tilts when he stands still.
            if (e.isHunting()) {          // arms reaching, head twitching
                rightArm.xRot = -1.5F + Mth.sin(age * 0.7F) * 0.15F;
                leftArm.xRot = -1.5F - Mth.sin(age * 0.7F) * 0.15F;
                rightSleeve.copyFrom(rightArm);
                leftSleeve.copyFrom(leftArm);
            }
            // hunched, lurching run
            body.xRot = e.isHunting() ? 0.35F : body.xRot;
            jacket.copyFrom(body);
            head.zRot = e.isHunting() ? Mth.sin(age * 2.3F) * 0.25F : e.stage() >= 4 && !e.isWatcher() && amount < 0.05F ? 0.4F : 0F;
            hat.copyFrom(head);
        }
    }

    private static class FriendRenderer extends HumanoidMobRenderer<FriendEntity, PlayerModel<FriendEntity>> {
        FriendRenderer(EntityRendererProvider.Context ctx) {
            super(ctx, new Model(ctx), 0.5F);
            addLayer(new ClownLayer(this));
            addLayer(new EyesLayer<FriendEntity, PlayerModel<FriendEntity>>(this) {
                @Override
                public RenderType renderType() {
                    return RenderType.eyes(texture("entity/eyes_watcher"));
                }

                @Override
                public void render(PoseStack pose, MultiBufferSource buffer, int light, FriendEntity e,
                                   float swing, float amount, float partial, float age, float yaw, float pitch) {
                    if (e.wearsYou()) return;
                    if (looksClown(e)) {
                        getParentModel().renderToBuffer(pose,
                                buffer.getBuffer(RenderType.eyes(texture("entity/eyes_clown"))),
                                15728640, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
                    } else if (e.isWatcher()) {
                        super.render(pose, buffer, light, e, swing, amount, partial, age, yaw, pitch);
                    } else if (e.stage() >= 5) {
                        getParentModel().renderToBuffer(pose,
                                buffer.getBuffer(RenderType.eyes(texture("entity/eyes_wrong"))),
                                15728640, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY,
                                1, 1, 1, 1);
                    }
                }
            });
        }

        @Override
        protected void scale(FriendEntity e, PoseStack pose, float partial) {
            float s = e.isClown() ? 1.2F : 1F;
            pose.scale(s, s, s);
        }

        @Override
        public ResourceLocation getTextureLocation(FriendEntity e) {
            if (looksClown(e)) return texture("entity/clown");
            if (e.wearsYou() && Minecraft.getInstance().player != null) {
                return Minecraft.getInstance().player.getSkinTextureLocation();
            }
            if (e.isWatcher()) return texture("entity/watcher");
            int look = e.stage() <= 2 ? 1 : e.stage() <= 4 ? 2 : 3;
            return texture("entity/friend_" + look);
        }
    }
}
