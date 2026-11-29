package com.thestalker.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/** Draws the stalker as a flat picture that always faces the camera. */
public class StalkerRenderer extends EntityRenderer<StalkerEntity> {
    public StalkerRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.0f;
    }

    @Override
    public ResourceLocation getTextureLocation(StalkerEntity entity) {
        return new ResourceLocation("stalker", "textures/entity/stalker" + entity.getImageIndex() + ".png");
    }

    /** Height in blocks of each picture (the width is the same, the pictures are square). */
    public static float heightForImage(int index) {
        switch (index) {
            case 2:
                return 7.0f;
            case 5:
            case 6:
                return 5.0f;
            case 1:
            case 3:
            case 4:
                return 4.0f;
            default:
                return 4.0f;
        }
    }

    @Override
    public void render(StalkerEntity entity, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight) {
        float height = entity.isSleepCat() ? 1.3f : heightForImage(entity.getImageIndex());
        float halfH = height / 2.0f;
        float halfW = height / 2.0f;

        poseStack.pushPose();
        poseStack.translate(0.0f, halfH, 0.0f);
        Camera camera = this.entityRenderDispatcher.camera;
        poseStack.mulPose(Axis.YP.rotationDegrees(-camera.getYRot()));
        poseStack.mulPose(Axis.XP.rotationDegrees(camera.getXRot()));
        poseStack.translate(0.0f, -halfH, 0.0f);

        Matrix4f pose = poseStack.last().pose();
        Matrix3f normal = poseStack.last().normal();
        VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(this.getTextureLocation(entity)));

        vc.vertex(pose, -halfW, 0.0f, 0.0f).color(255, 255, 255, 255).uv(0.0f, 1.0f)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(packedLight).normal(normal, 0.0f, 1.0f, 0.0f).endVertex();
        vc.vertex(pose, halfW, 0.0f, 0.0f).color(255, 255, 255, 255).uv(1.0f, 1.0f)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(packedLight).normal(normal, 0.0f, 1.0f, 0.0f).endVertex();
        vc.vertex(pose, halfW, height, 0.0f).color(255, 255, 255, 255).uv(1.0f, 0.0f)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(packedLight).normal(normal, 0.0f, 1.0f, 0.0f).endVertex();
        vc.vertex(pose, -halfW, height, 0.0f).color(255, 255, 255, 255).uv(0.0f, 0.0f)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(packedLight).normal(normal, 0.0f, 1.0f, 0.0f).endVertex();

        poseStack.popPose();
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }
}
