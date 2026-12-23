package com.example.riftvfx.client;

import com.example.riftvfx.RiftVfxMod;
import com.example.riftvfx.entity.RiftVfxEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.util.RenderUtils;

import java.util.Random;
import java.util.WeakHashMap;

public class RiftVfxRenderer extends GeoEntityRenderer<RiftVfxEntity> {
    private static final Identifier COIN_TEXTURE =
            new Identifier(RiftVfxMod.MOD_ID, "textures/entity/rift_vfx.png");

    // Dynamic texture cho tia lua (khong can them file PNG roi)
    private static Identifier sparkCutoutTexture = null;
    private static Identifier sparkSoftTexture = null;

    // Thong so vet nut (don vi: block)
    private static final float BASE_RIFT_Y = 3.0f;
    private static final float BASE_RIFT_LENGTH = 3.0f;
    private static final float TARGET_RIFT_Y = 25.0f;
    private static final float TARGET_LENGTH = 20.0f;
    private static final float SCALE_LENGTH = TARGET_LENGTH / BASE_RIFT_LENGTH;
    private static final float SCALE_WIDTH = SCALE_LENGTH;

    // Cau hinh buc tuong xu (giu nguyen tu v2.2.0)
    private static final float WALL_SPAWN_RATE = 1800.0f;
    private static final int MAX_FALLING_COINS = 3800;
    private static final int MAX_GROUND_COINS = 700;
    private static final float COIN_SIZE_MIN = 0.50f;
    private static final float COIN_SIZE_MAX = 0.72f;
    private static final float WALL_THICKNESS = 0.55f;
    private static final float TERM_VEL_MIN = 10.0f;
    private static final float TERM_VEL_MAX = 14.0f;
    private static final float VEL_DRAG = 2.8f;
    private static final float GROUND_GRAVITY = 22.0f;
    private static final float GROUND_CHANCE = 0.38f;
    private static final float GROUND_REST_SEC = 0.45f;
    private static final float GROUND_FADE_SEC = 0.20f;

    // Thông số tia lửa Dr. Strange — Rift VFX (từ Spark Lab Preview)
    private static final boolean SPARK_GRADIENT_COLOR = true;
    private static final boolean SPARK_SOFT_EMISSIVE  = false;
    private static final int     SPARK_BURST_PER_SEG  = 55;
    private static final float   SPARK_IDLE_RATE      = 160.0f;   // tia/giây
    private static final float   SPARK_LAUNCH_SPEED   = 13.0f;    // block/giây
    private static final float   SPARK_STREAK_SCALE   = 0.10f;    // giây
    private static final float   SPARK_SWIRL_SPREAD   = 0.75f;
    private static final float   SPARK_GRAVITY        = 18.0f;    // block/giây²
    private static final float   SPARK_DRAG           = 1.20f;
    private static final float   SPARK_LIFE_SEC       = 1.10f;    // giây
    private static final float   SPARK_WIDTH          = 0.09f;    // block
    private static final float   SPARK_BOUNCE         = 0.38f;

    private static final int MAX_SPARKS = 2400;

    // Toa do UV chinh xac cua 4 loai xu trong rift_vfx.png (2048 x 1024)
    private static final float TW = 2048.0f;
    private static final float TH = 1024.0f;
    private static final float[] FU0 = {1076f / TW, 1072f / TW, 1264f / TW, 1248f / TW};
    private static final float[] FV0 = {  52f / TH,  240f / TH,   48f / TH,  224f / TH};
    private static final float[] FU1 = {1164f / TW, 1168f / TW, 1360f / TW, 1376f / TW};
    private static final float[] FV1 = { 140f / TH,  332f / TH,  140f / TH,  352f / TH};
    private static final float[] BU0 = {1076f / TW, 1072f / TW, 1264f / TW, 1248f / TW};
    private static final float[] BV0 = { 564f / TH,  752f / TH,  560f / TH,  736f / TH};
    private static final float[] BU1 = {1164f / TW, 1168f / TW, 1360f / TW, 1376f / TW};
    private static final float[] BV1 = { 652f / TH,  844f / TH,  652f / TH,  864f / TH};

    // Trong so seg_01..seg_16 (bo 2 dau mut seg_01 & seg_16)
    private static final int SEG_COUNT = 16;
    private static final float[] SEG_WEIGHT = {
            0.0f, 2.2f, 2.48f, 2.81f, 4.36f, 3.33f, 4.31f, 4.45f,
            4.55f, 4.27f, 4.31f, 3.61f, 3.19f, 2.2f, 2.2f, 0.0f
    };

    private static final float PI_HALF = (float) (Math.PI * 0.5);
    private static final float TWO_PI = (float) (Math.PI * 2.0);

    private final WeakHashMap<RiftVfxEntity, CoinWallState> wallStates = new WeakHashMap<>();
    private final Matrix4f currentBaseInverse = new Matrix4f();
    private final Vector4f tmpVec = new Vector4f();
    private final Vector4f tmpHead = new Vector4f();
    private final Vector4f tmpTail = new Vector4f();
    private CoinWallState currentWallState = null;

    public RiftVfxRenderer(EntityRendererFactory.Context renderManager) {
        super(renderManager, new RiftVfxModel());
        this.shadowRadius = 0.0f;
    }

    @Override
    public RenderLayer getRenderType(RiftVfxEntity animatable, Identifier texture,
                                     @Nullable VertexConsumerProvider bufferSource, float partialTick) {
        return RenderLayer.getEntityTranslucentEmissive(texture);
    }

    private static void ensureSparkTextures() {
        if (sparkCutoutTexture == null) {
            sparkCutoutTexture = createSparkTexture(false);
        }
        if (sparkSoftTexture == null) {
            sparkSoftTexture = createSparkTexture(true);
        }
    }

    private static Identifier createSparkTexture(boolean soft) {
        int w = 32;
        int h = 8;
        NativeImage img = new NativeImage(w, h, true);
        for (int y = 0; y < h; y++) {
            float v = ((y + 0.5f) / h) * 2.0f - 1.0f;
            float av = Math.abs(v);
            for (int x = 0; x < w; x++) {
                float u = (x + 0.5f) / w; // 0 = duoi, 1 = dau tia
                float profile;
                if (u > 0.84f) {
                    profile = Math.max(0.14f, (1.0f - u) / 0.16f);
                } else {
                    profile = (float) Math.pow(Math.min(1.0f, u / 0.84f), 0.50);
                }
                int a;
                if (soft) {
                    float radial = Math.max(0.0f, 1.0f - av / Math.max(0.08f, profile));
                    a = clampColor(Math.round(255.0f * radial * radial * (0.20f + 0.80f * u)));
                } else {
                    a = (av <= profile) ? 255 : 0;
                }
                img.setColor(x, y, (a << 24) | 0x00FFFFFF);
            }
        }
        return MinecraftClient.getInstance().getTextureManager()
                .registerDynamicTexture(soft ? "riftvfx_spark_soft" : "riftvfx_spark_cutout",
                        new NativeImageBackedTexture(img));
    }

    @Override
    public void render(RiftVfxEntity entity, float entityYaw, float partialTick,
                       MatrixStack poseStack, VertexConsumerProvider bufferSource, int packedLight) {
        ensureSparkTextures();
        CoinWallState state = this.wallStates.computeIfAbsent(entity, e -> new CoinWallState(e.getId()));

        poseStack.push();
        poseStack.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-entityYaw));

        this.currentBaseInverse.set(poseStack.peek().getPositionMatrix()).invert();
        this.currentWallState = state;
        for (int i = 0; i < SEG_COUNT; i++) {
            state.segOpen[i] = false;
        }

        super.render(entity, 0.0f, partialTick, poseStack, bufferSource, LightmapTextureManager.MAX_LIGHT_COORDINATE);
        this.currentWallState = null;

        float openSec = (entity.age + partialTick) / 20.0f;
        float groundY = entity.getGroundOffsetY();
        boolean isClosing = entity.isClosing();

        updateCoinWall(state, openSec, groundY);
        updateSparks(state, openSec, groundY, isClosing);

        renderCoinWall(state, poseStack, bufferSource);
        renderSparks(state, poseStack, bufferSource, groundY);

        poseStack.pop();
    }

    @Override
    public void renderRecursively(
            MatrixStack poseStack,
            RiftVfxEntity animatable,
            GeoBone bone,
            RenderLayer renderType,
            VertexConsumerProvider bufferSource,
            VertexConsumer buffer,
            boolean isReRender,
            float partialTick,
            int packedLight,
            int packedOverlay,
            float red, float green, float blue, float alpha
    ) {
        String name = bone.getName();

        // Bo 44 dong xu cu cua GeckoLib
        if (name.equals("coins") || name.startsWith("coin_")) {
            return;
        }

        // An 10 khoi lap phuong spark_01..10 cu de thay bang he thong tia lua Dr. Strange
        if (name.equals("sparks") || name.startsWith("spark_")) {
            return;
        }

        // Vet nut (rift_body): nang len cao 25 block, dai 20 block
        if (name.equals("rift_body")) {
            poseStack.push();
            poseStack.translate(0.0f, TARGET_RIFT_Y - BASE_RIFT_Y, 0.0f);
            RenderUtils.translateMatrixToBone(poseStack, bone);
            RenderUtils.translateToPivotPoint(poseStack, bone);
            RenderUtils.rotateMatrixAroundBone(poseStack, bone);
            RenderUtils.scaleMatrixForBone(poseStack, bone);
            poseStack.scale(SCALE_WIDTH, SCALE_LENGTH, 1.0f);
            RenderUtils.translateAwayFromPivotPoint(poseStack, bone);

            if (!bone.isHidden()) {
                this.renderCubesOfBone(poseStack, bone, buffer, packedLight, packedOverlay, red, green, blue, alpha);
            }
            this.renderChildBones(poseStack, animatable, bone, renderType, bufferSource, buffer,
                    isReRender, partialTick, packedLight, packedOverlay, red, green, blue, alpha);
            poseStack.pop();
            return;
        }

        // Ghi lai vi tri & trang thai mo/dong cua tung manh rift_seg_01..16
        if (name.length() == 11 && name.startsWith("rift_seg_") && this.currentWallState != null) {
            int segIdx = parseSegIndex(name);
            if (segIdx >= 0 && segIdx < SEG_COUNT) {
                boolean isOpen = !bone.isHidden() && bone.getScaleX() > 0.20f && bone.getScaleY() > 0.20f;
                this.currentWallState.segOpen[segIdx] = isOpen;
                if (isOpen) {
                    poseStack.push();
                    RenderUtils.translateMatrixToBone(poseStack, bone);
                    RenderUtils.translateToPivotPoint(poseStack, bone);
                    RenderUtils.rotateMatrixAroundBone(poseStack, bone);
                    RenderUtils.scaleMatrixForBone(poseStack, bone);
                    RenderUtils.translateAwayFromPivotPoint(poseStack, bone);
                    // Dao dau X de khop chinh xac pixel khe nut tren UV north/south trong GeckoLib 4
                    this.tmpVec.set(
                            -bone.getPivotX() / 16.0f,
                            (bone.getPivotY() - 1.5f) / 16.0f,
                            bone.getPivotZ() / 16.0f,
                            1.0f
                    );
                    poseStack.peek().getPositionMatrix().transform(this.tmpVec);
                    this.currentBaseInverse.transform(this.tmpVec);
                    this.currentWallState.segX[segIdx] = this.tmpVec.x();
                    this.currentWallState.segY[segIdx] = this.tmpVec.y();
                    this.currentWallState.segZ[segIdx] = this.tmpVec.z();
                    this.currentWallState.segValid[segIdx] = true;
                    poseStack.pop();
                }
            }
        }

        super.renderRecursively(poseStack, animatable, bone, renderType, bufferSource, buffer,
                isReRender, partialTick, packedLight, packedOverlay, red, green, blue, alpha);
    }

    private static int parseSegIndex(String name) {
        int tens = name.charAt(9) - '0';
        int ones = name.charAt(10) - '0';
        if (tens < 0 || tens > 9 || ones < 0 || ones > 9) {
            return -1;
        }
        return tens * 10 + ones - 1;
    }

    // ==================== HE THONG BUC TUONG XU ====================

    private static void updateCoinWall(CoinWallState s, float openSec, float groundY) {
        if (s.lastOpenSec < 0.0f) {
            s.lastOpenSec = openSec;
            int warmSteps = Math.min(36, (int) (openSec / 0.05f));
            for (int w = 0; w < warmSteps; w++) {
                stepCoinWall(s, 0.05f, groundY);
            }
            return;
        }
        float dt = openSec - s.lastOpenSec;
        s.lastOpenSec = openSec;
        if (dt <= 0.0f) {
            return;
        }
        if (dt > 0.1f) {
            dt = 0.1f;
        }
        while (dt > 0.0f) {
            float sub = Math.min(dt, 0.033f);
            stepCoinWall(s, sub, groundY);
            dt -= sub;
        }
    }

    private static void stepCoinWall(CoinWallState s, float dt, float groundY) {
        int firstValid = -1;
        int lastValid = -1;
        float totalWeight = 0.0f;
        float fullWeight = 0.0f;
        for (int i = 1; i < SEG_COUNT - 1; i++) {
            fullWeight += SEG_WEIGHT[i];
            if (s.segValid[i]) {
                if (firstValid < 0) firstValid = i;
                lastValid = i;
            }
            if (s.segOpen[i] && s.segValid[i]) {
                totalWeight += SEG_WEIGHT[i];
            }
        }
        float ux = 0.0f, uz = 1.0f;
        if (firstValid >= 0 && lastValid > firstValid) {
            float dx = s.segX[lastValid] - s.segX[firstValid];
            float dz = s.segZ[lastValid] - s.segZ[firstValid];
            float len = (float) Math.hypot(dx, dz);
            if (len > 0.1f) {
                ux = dx / len;
                uz = dz / len;
            }
        }
        float nx = -uz;
        float nz = ux;

        if (totalWeight > 0.0f) {
            float rate = WALL_SPAWN_RATE * (totalWeight / fullWeight);
            s.spawnAcc += rate * dt;
            int toSpawn = (int) s.spawnAcc;
            s.spawnAcc -= toSpawn;
            for (int k = 0; k < toSpawn; k++) {
                if (s.fCount >= MAX_FALLING_COINS) {
                    break;
                }
                spawnFallingCoin(s, totalWeight, nx, nz, ux, uz);
            }
        }

        int i = 0;
        while (i < s.fCount) {
            float vy = s.fVy[i] + (-s.fVterm[i] - s.fVy[i]) * Math.min(1.0f, VEL_DRAG * dt);
            float x = s.fX[i] + s.fVx[i] * dt;
            float y = s.fY[i] + vy * dt;
            float z = s.fZ[i] + s.fVz[i] * dt;
            float size = s.fSize[i];
            s.fRx[i] += s.fWrx[i] * dt;
            s.fRy[i] += s.fWry[i] * dt;
            s.fRz[i] += s.fWrz[i] * dt;

            if (y <= groundY + 0.5f * size) {
                if (s.rng.nextFloat() < GROUND_CHANCE) {
                    pushGroundCoin(s, x, groundY + 0.5f * size, z,
                            s.fVx[i] * 1.5f + nx * randRange(s.rng, -2.2f, 2.2f) + ux * randRange(s.rng, -0.8f, 0.8f),
                            Math.abs(vy) * randRange(s.rng, 0.16f, 0.30f),
                            s.fVz[i] * 1.5f + nz * randRange(s.rng, -2.2f, 2.2f) + uz * randRange(s.rng, -0.8f, 0.8f),
                            size, s.fRx[i], s.fRy[i], s.fRz[i], s.fType[i]);
                }
                s.removeFalling(i);
            } else {
                s.fX[i] = x;
                s.fY[i] = y;
                s.fZ[i] = z;
                s.fVy[i] = vy;
                i++;
            }
        }

        int j = 0;
        while (j < s.gCount) {
            if (s.gState[j] == 0) {
                float vy = s.gVy[j] - GROUND_GRAVITY * dt;
                float x = s.gX[j] + s.gVx[j] * dt;
                float y = s.gY[j] + vy * dt;
                float z = s.gZ[j] + s.gVz[j] * dt;
                s.gRx[j] += 7.5f * dt;
                s.gRy[j] += 4.5f * dt;
                if (y <= groundY + 0.04f) {
                    s.gY[j] = groundY + 0.04f;
                    s.gX[j] = x;
                    s.gZ[j] = z;
                    s.gRx[j] = PI_HALF;
                    s.gState[j] = 1;
                    s.gTimer[j] = 0.0f;
                } else {
                    s.gX[j] = x;
                    s.gY[j] = y;
                    s.gZ[j] = z;
                    s.gVy[j] = vy;
                }
                j++;
            } else {
                s.gTimer[j] += dt;
                if (s.gTimer[j] >= GROUND_REST_SEC + GROUND_FADE_SEC) {
                    s.removeGround(j);
                } else {
                    j++;
                }
            }
        }
    }

    private static void spawnFallingCoin(CoinWallState s, float totalWeight, float nx, float nz, float ux, float uz) {
        float pick = s.rng.nextFloat() * totalWeight;
        int chosen = 1;
        for (int i = 1; i < SEG_COUNT - 1; i++) {
            if (s.segOpen[i] && s.segValid[i]) {
                pick -= SEG_WEIGHT[i];
                if (pick <= 0.0f) {
                    chosen = i;
                    break;
                }
            }
        }
        float frac = randRange(s.rng, -0.5f, 0.5f);
        int neighbor = Math.max(1, Math.min(SEG_COUNT - 2, chosen + (frac >= 0.0f ? 1 : -1)));
        float bx, by, bz;
        if (s.segValid[neighbor] && s.segOpen[neighbor]) {
            float t = Math.abs(frac);
            bx = s.segX[chosen] * (1.0f - t) + s.segX[neighbor] * t;
            by = s.segY[chosen] * (1.0f - t) + s.segY[neighbor] * t;
            bz = s.segZ[chosen] * (1.0f - t) + s.segZ[neighbor] * t;
        } else {
            bx = s.segX[chosen];
            by = s.segY[chosen];
            bz = s.segZ[chosen];
        }

        float offPerp = randRange(s.rng, -WALL_THICKNESS, WALL_THICKNESS);
        float offAlong = randRange(s.rng, -0.25f, 0.25f);
        float rType = s.rng.nextFloat();
        byte type = (rType < 0.50f) ? (byte) 0 : (rType < 0.68f) ? (byte) 1 : (rType < 0.86f) ? (byte) 2 : (byte) 3;

        int idx = s.fCount++;
        s.fX[idx] = bx + nx * offPerp + ux * offAlong;
        s.fY[idx] = by - 0.12f + randRange(s.rng, -0.10f, 0.10f);
        s.fZ[idx] = bz + nz * offPerp + uz * offAlong;
        s.fVx[idx] = nx * randRange(s.rng, -0.60f, 0.60f) + ux * randRange(s.rng, -0.25f, 0.25f);
        s.fVy[idx] = randRange(s.rng, -7.0f, -3.5f);
        s.fVz[idx] = nz * randRange(s.rng, -0.60f, 0.60f) + uz * randRange(s.rng, -0.25f, 0.25f);
        s.fVterm[idx] = randRange(s.rng, TERM_VEL_MIN, TERM_VEL_MAX);
        s.fSize[idx] = randRange(s.rng, COIN_SIZE_MIN, COIN_SIZE_MAX);
        s.fRx[idx] = randRange(s.rng, -1.1f, 1.1f);
        s.fRy[idx] = randRange(s.rng, 0.0f, TWO_PI);
        s.fRz[idx] = randRange(s.rng, 0.0f, TWO_PI);
        s.fWrx[idx] = randRange(s.rng, -8.5f, 8.5f);
        s.fWry[idx] = randRange(s.rng, -7.5f, 7.5f);
        s.fWrz[idx] = randRange(s.rng, -5.0f, 5.0f);
        s.fType[idx] = type;
    }

    private static void pushGroundCoin(CoinWallState s, float x, float y, float z,
                                       float vx, float vy, float vz, float size,
                                       float rx, float ry, float rz, byte type) {
        int idx;
        if (s.gCount < MAX_GROUND_COINS) {
            idx = s.gCount++;
        } else {
            idx = s.gOverwrite;
            s.gOverwrite = (s.gOverwrite + 1) % MAX_GROUND_COINS;
        }
        s.gX[idx] = x;
        s.gY[idx] = y;
        s.gZ[idx] = z;
        s.gVx[idx] = vx;
        s.gVy[idx] = vy;
        s.gVz[idx] = vz;
        s.gSize[idx] = size;
        s.gRx[idx] = rx;
        s.gRy[idx] = ry;
        s.gRz[idx] = rz;
        s.gState[idx] = 0;
        s.gTimer[idx] = 0.0f;
        s.gType[idx] = type;
    }

    private static void renderCoinWall(CoinWallState s, MatrixStack poseStack, VertexConsumerProvider bufferSource) {
        if (s.fCount == 0 && s.gCount == 0) {
            return;
        }
        VertexConsumer vc = bufferSource.getBuffer(RenderLayer.getEntityCutout(COIN_TEXTURE));
        MatrixStack.Entry entry = poseStack.peek();
        Matrix4f posMat = entry.getPositionMatrix();
        Matrix3f nrmMat = entry.getNormalMatrix();

        for (int i = 0; i < s.fCount; i++) {
            emitCoin(vc, posMat, nrmMat,
                    s.fX[i], s.fY[i], s.fZ[i],
                    s.fSize[i], s.fRx[i], s.fRy[i], s.fRz[i], s.fType[i]);
        }
        for (int j = 0; j < s.gCount; j++) {
            float sz = s.gSize[j];
            if (s.gState[j] == 1 && s.gTimer[j] > GROUND_REST_SEC) {
                float fade = 1.0f - (s.gTimer[j] - GROUND_REST_SEC) / GROUND_FADE_SEC;
                if (fade <= 0.01f) continue;
                sz *= fade;
            }
            emitCoin(vc, posMat, nrmMat,
                    s.gX[j], s.gY[j], s.gZ[j],
                    sz, s.gRx[j], s.gRy[j], s.gRz[j], s.gType[j]);
        }
    }

    private static void emitCoin(
            VertexConsumer vc, Matrix4f posMat, Matrix3f nrmMat,
            float px, float py, float pz, float diameter,
            float rx, float ry, float rz, byte type
    ) {
        float r = diameter * 0.5f;
        float ht = diameter * 0.03f;

        float cx = (float) Math.cos(rx), sx = (float) Math.sin(rx);
        float cy = (float) Math.cos(ry), sy = (float) Math.sin(ry);
        float cz = (float) Math.cos(rz), sz = (float) Math.sin(rz);

        float xx = cy,        xy = 0.0f, xz = -sy;
        float yx = sx * sy,   yy = cx,   yz = sx * cy;
        float nx = cx * sy,   ny = -sx,  nz = cx * cy;

        float cxx = xx * cz + yx * sz;
        float cxy = xy * cz + yy * sz;
        float cxz = xz * cz + yz * sz;
        float cyx = -xx * sz + yx * cz;
        float cyy = -xy * sz + yy * cz;
        float cyz = -xz * sz + yz * cz;

        float rxx = cxx * r, rxy = cxy * r, rxz = cxz * r;
        float ryx = cyx * r, ryy = cyy * r, ryz = cyz * r;
        float hnx = nx * ht, hny = ny * ht, hnz = nz * ht;

        float fu0 = FU0[type], fv0 = FV0[type], fu1 = FU1[type], fv1 = FV1[type];
        float bu0 = BU0[type], bv0 = BV0[type], bu1 = BU1[type], bv1 = BV1[type];

        float fx = px + hnx, fy = py + hny, fz = pz + hnz;
        vc.vertex(posMat, fx - rxx - ryx, fy - rxy - ryy, fz - rxz - ryz).color(255, 255, 255, 255).texture(fu0, fv1).overlay(OverlayTexture.DEFAULT_UV).light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(nrmMat, nx, ny, nz).next();
        vc.vertex(posMat, fx + rxx - ryx, fy + rxy - ryy, fz + rxz - ryz).color(255, 255, 255, 255).texture(fu1, fv1).overlay(OverlayTexture.DEFAULT_UV).light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(nrmMat, nx, ny, nz).next();
        vc.vertex(posMat, fx + rxx + ryx, fy + rxy + ryy, fz + rxz + ryz).color(255, 255, 255, 255).texture(fu1, fv0).overlay(OverlayTexture.DEFAULT_UV).light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(nrmMat, nx, ny, nz).next();
        vc.vertex(posMat, fx - rxx + ryx, fy - rxy + ryy, fz - rxz + ryz).color(255, 255, 255, 255).texture(fu0, fv0).overlay(OverlayTexture.DEFAULT_UV).light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(nrmMat, nx, ny, nz).next();

        float bx = px - hnx, by = py - hny, bz = pz - hnz;
        vc.vertex(posMat, bx + rxx - ryx, by + rxy - ryy, bz + rxz - ryz).color(255, 255, 255, 255).texture(bu0, bv1).overlay(OverlayTexture.DEFAULT_UV).light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(nrmMat, -nx, -ny, -nz).next();
        vc.vertex(posMat, bx - rxx - ryx, by - rxy - ryy, bz - rxz - ryz).color(255, 255, 255, 255).texture(bu1, bv1).overlay(OverlayTexture.DEFAULT_UV).light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(nrmMat, -nx, -ny, -nz).next();
        vc.vertex(posMat, bx - rxx + ryx, by - rxy + ryy, bz - rxz + ryz).color(255, 255, 255, 255).texture(bu1, bv0).overlay(OverlayTexture.DEFAULT_UV).light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(nrmMat, -nx, -ny, -nz).next();
        vc.vertex(posMat, bx + rxx + ryx, by + rxy + ryy, bz + rxz + ryz).color(255, 255, 255, 255).texture(bu0, bv0).overlay(OverlayTexture.DEFAULT_UV).light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(nrmMat, -nx, -ny, -nz).next();
    }

    // ==================== HE THONG TIA LUA DR. STRANGE ====================

    private static void updateSparks(CoinWallState s, float openSec, float groundY, boolean isClosing) {
        float dt;
        if (s.lastSparkSec < 0.0f) {
            s.lastSparkSec = openSec;
            if (openSec > 1.2f || isClosing) {
                for (int i = 0; i < SEG_COUNT; i++) {
                    s.segPrevOpen[i] = s.segOpen[i];
                }
                return;
            }
            dt = 0.0f;
        } else {
            dt = openSec - s.lastSparkSec;
            s.lastSparkSec = openSec;
            if (dt < 0.0f) {
                return;
            }
            if (dt > 0.1f) {
                dt = 0.1f;
            }
        }

        int firstValid = -1;
        int lastValid = -1;
        for (int i = 1; i < SEG_COUNT - 1; i++) {
            if (s.segValid[i]) {
                if (firstValid < 0) firstValid = i;
                lastValid = i;
            }
        }
        float ux = 0.0f, uz = 1.0f;
        if (firstValid >= 0 && lastValid > firstValid) {
            float dx = s.segX[lastValid] - s.segX[firstValid];
            float dz = s.segZ[lastValid] - s.segZ[firstValid];
            float len = (float) Math.hypot(dx, dz);
            if (len > 0.1f) {
                ux = dx / len;
                uz = dz / len;
            }
        }
        float nx = -uz;
        float nz = ux;

        // No chum tia lua ngay tai tung dot rift_seg_02..15 vua xe mo
        if (!isClosing) {
            for (int i = 1; i < SEG_COUNT - 1; i++) {
                if (s.segOpen[i] && s.segValid[i] && !s.segPrevOpen[i]) {
                    float colorT = (i - 1) / (float) (SEG_COUNT - 3);
                    for (int k = 0; k < SPARK_BURST_PER_SEG; k++) {
                        if (s.spCount >= MAX_SPARKS) {
                            break;
                        }
                        spawnBurstSpark(s, s.segX[i], s.segY[i], s.segZ[i], ux, uz, nx, nz, colorT);
                    }
                }
            }
        }
        for (int i = 0; i < SEG_COUNT; i++) {
            s.segPrevOpen[i] = s.segOpen[i];
        }

        while (dt > 0.0f) {
            float sub = Math.min(dt, 0.033f);
            stepSparks(s, sub, groundY, ux, uz, nx, nz);
            dt -= sub;
        }
    }

    private static void stepSparks(CoinWallState s, float dt, float groundY,
                                   float ux, float uz, float nx, float nz) {
        float totalWeight = 0.0f;
        float fullWeight = 0.0f;
        for (int i = 1; i < SEG_COUNT - 1; i++) {
            fullWeight += SEG_WEIGHT[i];
            if (s.segOpen[i] && s.segValid[i]) {
                totalWeight += SEG_WEIGHT[i];
            }
        }

        // Phun tia lua duy tri doc hai mep khe nut trong suot pha idle
        if (totalWeight > 0.0f) {
            float rate = SPARK_IDLE_RATE * (totalWeight / fullWeight);
            s.sparkSpawnAcc += rate * dt;
            int toSpawn = (int) s.sparkSpawnAcc;
            s.sparkSpawnAcc -= toSpawn;
            for (int k = 0; k < toSpawn; k++) {
                if (s.spCount >= MAX_SPARKS) {
                    break;
                }
                spawnIdleSpark(s, totalWeight, ux, uz, nx, nz);
            }
        }

        float dragFactor = (float) Math.exp(-SPARK_DRAG * dt);
        int i = 0;
        while (i < s.spCount) {
            float age = s.spAge[i] + dt;
            if (age >= s.spMaxLife[i]) {
                s.removeSpark(i);
                continue;
            }

            float swirl = s.spSwirl[i];
            float ax = -s.spVz[i] * swirl;
            float az =  s.spVx[i] * swirl;

            float vx = (s.spVx[i] + ax * dt) * dragFactor;
            float vy = (s.spVy[i] - SPARK_GRAVITY * dt) * dragFactor;
            float vz = (s.spVz[i] + az * dt) * dragFactor;

            float x = s.spX[i] + vx * dt;
            float y = s.spY[i] + vy * dt;
            float z = s.spZ[i] + vz * dt;

            if (y <= groundY + 0.03f) {
                y = groundY + 0.03f;
                if (vy < -0.6f) {
                    float impactVy = -vy;
                    vy = impactVy * SPARK_BOUNCE;
                    vx *= 0.65f;
                    vz *= 0.65f;
                    if (!s.spBounced[i]) {
                        s.spBounced[i] = true;
                        if (!s.spIsEmber[i] && impactVy > 4.0f && s.spCount < MAX_SPARKS) {
                            spawnBounceEmber(s, x, groundY + 0.04f, z, impactVy, s.spColorT[i]);
                        }
                    }
                } else {
                    vy = 0.0f;
                    vx *= 0.80f;
                    vz *= 0.80f;
                    age += dt * 1.8f;
                }
            }

            s.spX[i] = x;
            s.spY[i] = y;
            s.spZ[i] = z;
            s.spVx[i] = vx;
            s.spVy[i] = vy;
            s.spVz[i] = vz;
            s.spAge[i] = age;
            i++;
        }
    }

    private static void spawnBurstSpark(CoinWallState s, float bx, float by, float bz,
                                        float ux, float uz, float nx, float nz, float colorT) {
        Random rng = s.rng;
        float speed = SPARK_LAUNCH_SPEED * randRange(rng, 0.45f, 1.35f);
        float along = randRange(rng, -0.35f, 0.95f);
        float perp = randRange(rng, -1.0f, 1.0f) * (0.45f + SPARK_SWIRL_SPREAD * 1.25f);
        float up = randRange(rng, -0.55f, 1.15f);
        float invLen = 1.0f / Math.max(0.001f, (float) Math.sqrt(along * along + perp * perp + up * up));

        int idx = s.spCount++;
        s.spX[idx] = bx + ux * randRange(rng, -0.35f, 0.35f) + nx * randRange(rng, -0.30f, 0.30f);
        s.spY[idx] = by + randRange(rng, -0.25f, 0.25f);
        s.spZ[idx] = bz + uz * randRange(rng, -0.35f, 0.35f) + nz * randRange(rng, -0.30f, 0.30f);
        s.spVx[idx] = (ux * along + nx * perp) * invLen * speed;
        s.spVy[idx] = up * invLen * speed;
        s.spVz[idx] = (uz * along + nz * perp) * invLen * speed;
        s.spAge[idx] = 0.0f;
        s.spMaxLife[idx] = SPARK_LIFE_SEC * randRange(rng, 0.65f, 1.35f);
        s.spColorT[idx] = clamp01(colorT + randRange(rng, -0.06f, 0.06f));
        s.spSize[idx] = randRange(rng, 0.80f, 1.35f);
        s.spSwirl[idx] = randRange(rng, -0.85f, 0.85f) * SPARK_SWIRL_SPREAD;
        s.spBounced[idx] = false;
        s.spIsEmber[idx] = false;
    }

    private static void spawnIdleSpark(CoinWallState s, float totalWeight,
                                       float ux, float uz, float nx, float nz) {
        Random rng = s.rng;
        float pick = rng.nextFloat() * totalWeight;
        int chosen = 1;
        for (int i = 1; i < SEG_COUNT - 1; i++) {
            if (s.segOpen[i] && s.segValid[i]) {
                pick -= SEG_WEIGHT[i];
                if (pick <= 0.0f) {
                    chosen = i;
                    break;
                }
            }
        }
        float frac = randRange(rng, -0.5f, 0.5f);
        int neighbor = Math.max(1, Math.min(SEG_COUNT - 2, chosen + (frac >= 0.0f ? 1 : -1)));
        float bx, by, bz, segPos;
        if (s.segValid[neighbor] && s.segOpen[neighbor]) {
            float t = Math.abs(frac);
            bx = s.segX[chosen] * (1.0f - t) + s.segX[neighbor] * t;
            by = s.segY[chosen] * (1.0f - t) + s.segY[neighbor] * t;
            bz = s.segZ[chosen] * (1.0f - t) + s.segZ[neighbor] * t;
            segPos = chosen * (1.0f - t) + neighbor * t;
        } else {
            bx = s.segX[chosen];
            by = s.segY[chosen];
            bz = s.segZ[chosen];
            segPos = chosen;
        }

        float colorT = clamp01((segPos - 1.0f) / (float) (SEG_COUNT - 3));
        float speed = SPARK_LAUNCH_SPEED * randRange(rng, 0.30f, 0.90f);
        float sideSign = rng.nextBoolean() ? 1.0f : -1.0f;
        float along = randRange(rng, -0.65f, 0.65f);
        float perp = sideSign * randRange(rng, 0.35f, 0.95f + SPARK_SWIRL_SPREAD * 0.60f);
        float up = randRange(rng, -0.65f, 0.85f);
        float invLen = 1.0f / Math.max(0.001f, (float) Math.sqrt(along * along + perp * perp + up * up));

        int idx = s.spCount++;
        s.spX[idx] = bx + nx * sideSign * randRange(rng, 0.15f, 0.55f) + ux * randRange(rng, -0.20f, 0.20f);
        s.spY[idx] = by + randRange(rng, -0.25f, 0.25f);
        s.spZ[idx] = bz + nz * sideSign * randRange(rng, 0.15f, 0.55f) + uz * randRange(rng, -0.20f, 0.20f);
        s.spVx[idx] = (ux * along + nx * perp) * invLen * speed;
        s.spVy[idx] = up * invLen * speed;
        s.spVz[idx] = (uz * along + nz * perp) * invLen * speed;
        s.spAge[idx] = 0.0f;
        s.spMaxLife[idx] = SPARK_LIFE_SEC * randRange(rng, 0.50f, 1.15f);
        s.spColorT[idx] = clamp01(colorT + randRange(rng, -0.05f, 0.05f));
        s.spSize[idx] = randRange(rng, 0.65f, 1.15f);
        s.spSwirl[idx] = randRange(rng, -0.70f, 0.70f) * SPARK_SWIRL_SPREAD;
        s.spBounced[idx] = false;
        s.spIsEmber[idx] = false;
    }

    private static void spawnBounceEmber(CoinWallState s, float x, float y, float z,
                                         float impactVy, float colorT) {
        Random rng = s.rng;
        float angle = randRange(rng, 0.0f, TWO_PI);
        float horiz = randRange(rng, 1.2f, 3.8f);
        int idx = s.spCount++;
        s.spX[idx] = x;
        s.spY[idx] = y;
        s.spZ[idx] = z;
        s.spVx[idx] = (float) Math.cos(angle) * horiz;
        s.spVy[idx] = Math.min(6.0f, impactVy * SPARK_BOUNCE * randRange(rng, 0.85f, 1.35f));
        s.spVz[idx] = (float) Math.sin(angle) * horiz;
        s.spAge[idx] = 0.0f;
        s.spMaxLife[idx] = SPARK_LIFE_SEC * randRange(rng, 0.18f, 0.34f);
        s.spColorT[idx] = colorT;
        s.spSize[idx] = randRange(rng, 0.45f, 0.75f);
        s.spSwirl[idx] = 0.0f;
        s.spBounced[idx] = true;
        s.spIsEmber[idx] = true;
    }

    private void renderSparks(CoinWallState s, MatrixStack poseStack,
                              VertexConsumerProvider bufferSource, float groundY) {
        if (s.spCount == 0) {
            return;
        }
        RenderLayer layer = SPARK_SOFT_EMISSIVE
                ? RenderLayer.getEntityTranslucentEmissive(sparkSoftTexture)
                : RenderLayer.getEntityCutoutNoCull(sparkCutoutTexture);
        VertexConsumer vc = bufferSource.getBuffer(layer);
        MatrixStack.Entry entry = poseStack.peek();
        Matrix4f posMat = entry.getPositionMatrix();
        Matrix3f nrmMat = entry.getNormalMatrix();

        for (int i = 0; i < s.spCount; i++) {
            float vx = s.spVx[i], vy = s.spVy[i], vz = s.spVz[i];
            float speed = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
            float dx, dy, dz;
            if (speed > 1.0e-4f) {
                float inv = 1.0f / speed;
                dx = vx * inv;
                dy = vy * inv;
                dz = vz * inv;
            } else {
                dx = 0.0f;
                dy = -1.0f;
                dz = 0.0f;
            }

            float lifeFrac = clamp01(s.spAge[i] / s.spMaxLife[i]);
            float heat = 1.0f - lifeFrac;
            float shrink = Math.min(1.0f, heat / 0.45f);

            float len = Math.min(2.6f, Math.max(SPARK_WIDTH * 1.8f, speed * SPARK_STREAK_SCALE))
                    * (0.35f + 0.65f * shrink);

            float hxLocal = s.spX[i];
            float hyLocal = s.spY[i];
            float hzLocal = s.spZ[i];
            float txLocal = hxLocal - dx * len;
            float tyLocal = Math.max(groundY + 0.01f, hyLocal - dy * len);
            float tzLocal = hzLocal - dz * len;

            this.tmpHead.set(hxLocal, hyLocal, hzLocal, 1.0f);
            posMat.transform(this.tmpHead);
            this.tmpTail.set(txLocal, tyLocal, tzLocal, 1.0f);
            posMat.transform(this.tmpTail);

            float hx = this.tmpHead.x(), hy = this.tmpHead.y(), hz = this.tmpHead.z();
            float tx = this.tmpTail.x(), ty = this.tmpTail.y(), tz = this.tmpTail.z();

            // Vector vuong goc dong thoi voi truc tia lua & tia nhin tu camera (0, 0, 0)
            float ax = hx - tx, ay = hy - ty, az = hz - tz;
            float cx = -hx, cy = -hy, cz = -hz;
            float sx = ay * cz - az * cy;
            float sy = az * cx - ax * cz;
            float sz = ax * cy - ay * cx;
            float sLen = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
            if (sLen < 1.0e-5f) {
                sx = 1.0f;
                sy = 0.0f;
                sz = 0.0f;
            } else {
                float inv = 1.0f / sLen;
                sx *= inv;
                sy *= inv;
                sz *= inv;
            }

            float widthScale = SPARK_SOFT_EMISSIVE ? (0.65f + 0.35f * shrink) : Math.max(0.25f, shrink);
            float hwHead = (SPARK_WIDTH * 0.5f) * s.spSize[i] * widthScale;
            float hwTail = hwHead * 0.28f;

            // Mau nong o dau -> cam/xanh ngoc o duoi
            float tipR, tipG, tipB, midR, midG, midB, tailBaseR, tailBaseG, tailBaseB;
            if (SPARK_GRADIENT_COLOR) {
                float gt = s.spColorT[i];
                if (gt < 0.5f) {
                    float f = gt * 2.0f;
                    tipR = lerp(255.0f, 255.0f, f);
                    tipG = lerp(250.0f, 255.0f, f);
                    tipB = lerp(200.0f, 230.0f, f);

                    midR = lerp(255.0f, 220.0f, f);
                    midG = lerp(168.0f, 240.0f, f);
                    midB = lerp(38.0f, 118.0f, f);

                    tailBaseR = lerp(230.0f, 125.0f, f);
                    tailBaseG = lerp(82.0f, 205.0f, f);
                    tailBaseB = lerp(12.0f, 82.0f, f);
                } else {
                    float f = (gt - 0.5f) * 2.0f;
                    tipR = lerp(255.0f, 225.0f, f);
                    tipG = lerp(255.0f, 255.0f, f);
                    tipB = lerp(230.0f, 242.0f, f);

                    midR = lerp(220.0f, 54.0f, f);
                    midG = lerp(240.0f, 238.0f, f);
                    midB = lerp(118.0f, 178.0f, f);

                    tailBaseR = lerp(125.0f, 18.0f, f);
                    tailBaseG = lerp(205.0f, 175.0f, f);
                    tailBaseB = lerp(82.0f, 138.0f, f);
                }
            } else {
                tipR = 255.0f; tipG = 252.0f; tipB = 215.0f;
                midR = 255.0f; midG = 178.0f; midB = 42.0f;
                tailBaseR = 228.0f; tailBaseG = 72.0f; tailBaseB = 10.0f;
            }

            float headMix = Math.min(1.0f, heat / 0.35f);
            int hR = clampColor(Math.round(lerp(tailBaseR, lerp(midR, tipR, heat * 0.85f), headMix)));
            int hG = clampColor(Math.round(lerp(tailBaseG, lerp(midG, tipG, heat * 0.85f), headMix)));
            int hB = clampColor(Math.round(lerp(tailBaseB, lerp(midB, tipB, heat * 0.85f), headMix)));

            int tR = clampColor(Math.round(lerp(tailBaseR, midR, heat * 0.45f)));
            int tG = clampColor(Math.round(lerp(tailBaseG, midG, heat * 0.45f)));
            int tB = clampColor(Math.round(lerp(tailBaseB, midB, heat * 0.45f)));

            int hA, tA;
            if (SPARK_SOFT_EMISSIVE) {
                hA = clampColor(Math.round(255.0f * Math.min(1.0f, heat / 0.40f)));
                tA = clampColor(Math.round(hA * 0.28f));
            } else {
                hA = 255;
                tA = 255;
            }

            vc.vertex(hx - sx * hwHead, hy - sy * hwHead, hz - sz * hwHead)
                    .color(hR, hG, hB, hA).texture(1.0f, 1.0f)
                    .overlay(OverlayTexture.DEFAULT_UV)
                    .light(LightmapTextureManager.MAX_LIGHT_COORDINATE)
                    .normal(nrmMat, 0.0f, 1.0f, 0.0f).next();
            vc.vertex(hx + sx * hwHead, hy + sy * hwHead, hz + sz * hwHead)
                    .color(hR, hG, hB, hA).texture(1.0f, 0.0f)
                    .overlay(OverlayTexture.DEFAULT_UV)
                    .light(LightmapTextureManager.MAX_LIGHT_COORDINATE)
                    .normal(nrmMat, 0.0f, 1.0f, 0.0f).next();
            vc.vertex(tx + sx * hwTail, ty + sy * hwTail, tz + sz * hwTail)
                    .color(tR, tG, tB, tA).texture(0.0f, 0.0f)
                    .overlay(OverlayTexture.DEFAULT_UV)
                    .light(LightmapTextureManager.MAX_LIGHT_COORDINATE)
                    .normal(nrmMat, 0.0f, 1.0f, 0.0f).next();
            vc.vertex(tx - sx * hwTail, ty - sy * hwTail, tz - sz * hwTail)
                    .color(tR, tG, tB, tA).texture(0.0f, 1.0f)
                    .overlay(OverlayTexture.DEFAULT_UV)
                    .light(LightmapTextureManager.MAX_LIGHT_COORDINATE)
                    .normal(nrmMat, 0.0f, 1.0f, 0.0f).next();
        }
    }

    private static float randRange(Random rng, float min, float max) {
        return min + rng.nextFloat() * (max - min);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float clamp01(float v) {
        return v < 0.0f ? 0.0f : (v > 1.0f ? 1.0f : v);
    }

    private static int clampColor(int v) {
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }

    private static final class CoinWallState {
        final Random rng;
        float lastOpenSec = -1.0f;
        float lastSparkSec = -1.0f;
        float spawnAcc = 0.0f;
        float sparkSpawnAcc = 0.0f;

        final float[] segX = new float[SEG_COUNT];
        final float[] segY = new float[SEG_COUNT];
        final float[] segZ = new float[SEG_COUNT];
        final boolean[] segOpen = new boolean[SEG_COUNT];
        final boolean[] segPrevOpen = new boolean[SEG_COUNT];
        final boolean[] segValid = new boolean[SEG_COUNT];

        // Mang xu dang roi
        int fCount = 0;
        final float[] fX = new float[MAX_FALLING_COINS];
        final float[] fY = new float[MAX_FALLING_COINS];
        final float[] fZ = new float[MAX_FALLING_COINS];
        final float[] fVx = new float[MAX_FALLING_COINS];
        final float[] fVy = new float[MAX_FALLING_COINS];
        final float[] fVz = new float[MAX_FALLING_COINS];
        final float[] fVterm = new float[MAX_FALLING_COINS];
        final float[] fSize = new float[MAX_FALLING_COINS];
        final float[] fRx = new float[MAX_FALLING_COINS];
        final float[] fRy = new float[MAX_FALLING_COINS];
        final float[] fRz = new float[MAX_FALLING_COINS];
        final float[] fWrx = new float[MAX_FALLING_COINS];
        final float[] fWry = new float[MAX_FALLING_COINS];
        final float[] fWrz = new float[MAX_FALLING_COINS];
        final byte[] fType = new byte[MAX_FALLING_COINS];

        // Mang xu cham dat
        int gCount = 0;
        int gOverwrite = 0;
        final float[] gX = new float[MAX_GROUND_COINS];
        final float[] gY = new float[MAX_GROUND_COINS];
        final float[] gZ = new float[MAX_GROUND_COINS];
        final float[] gVx = new float[MAX_GROUND_COINS];
        final float[] gVy = new float[MAX_GROUND_COINS];
        final float[] gVz = new float[MAX_GROUND_COINS];
        final float[] gSize = new float[MAX_GROUND_COINS];
        final float[] gRx = new float[MAX_GROUND_COINS];
        final float[] gRy = new float[MAX_GROUND_COINS];
        final float[] gRz = new float[MAX_GROUND_COINS];
        final byte[] gState = new byte[MAX_GROUND_COINS];
        final float[] gTimer = new float[MAX_GROUND_COINS];
        final byte[] gType = new byte[MAX_GROUND_COINS];

        // Mang tia lua Dr. Strange
        int spCount = 0;
        final float[] spX = new float[MAX_SPARKS];
        final float[] spY = new float[MAX_SPARKS];
        final float[] spZ = new float[MAX_SPARKS];
        final float[] spVx = new float[MAX_SPARKS];
        final float[] spVy = new float[MAX_SPARKS];
        final float[] spVz = new float[MAX_SPARKS];
        final float[] spAge = new float[MAX_SPARKS];
        final float[] spMaxLife = new float[MAX_SPARKS];
        final float[] spColorT = new float[MAX_SPARKS];
        final float[] spSize = new float[MAX_SPARKS];
        final float[] spSwirl = new float[MAX_SPARKS];
        final boolean[] spBounced = new boolean[MAX_SPARKS];
        final boolean[] spIsEmber = new boolean[MAX_SPARKS];

        CoinWallState(int seed) {
            this.rng = new Random(seed * 31L + 1337L);
        }

        void removeFalling(int idx) {
            int last = --this.fCount;
            if (idx != last) {
                this.fX[idx] = this.fX[last];
                this.fY[idx] = this.fY[last];
                this.fZ[idx] = this.fZ[last];
                this.fVx[idx] = this.fVx[last];
                this.fVy[idx] = this.fVy[last];
                this.fVz[idx] = this.fVz[last];
                this.fVterm[idx] = this.fVterm[last];
                this.fSize[idx] = this.fSize[last];
                this.fRx[idx] = this.fRx[last];
                this.fRy[idx] = this.fRy[last];
                this.fRz[idx] = this.fRz[last];
                this.fWrx[idx] = this.fWrx[last];
                this.fWry[idx] = this.fWry[last];
                this.fWrz[idx] = this.fWrz[last];
                this.fType[idx] = this.fType[last];
            }
        }

        void removeGround(int idx) {
            int last = --this.gCount;
            if (idx != last) {
                this.gX[idx] = this.gX[last];
                this.gY[idx] = this.gY[last];
                this.gZ[idx] = this.gZ[last];
                this.gVx[idx] = this.gVx[last];
                this.gVy[idx] = this.gVy[last];
                this.gVz[idx] = this.gVz[last];
                this.gSize[idx] = this.gSize[last];
                this.gRx[idx] = this.gRx[last];
                this.gRy[idx] = this.gRy[last];
                this.gRz[idx] = this.gRz[last];
                this.gState[idx] = this.gState[last];
                this.gTimer[idx] = this.gTimer[last];
                this.gType[idx] = this.gType[last];
            }
        }

        void removeSpark(int idx) {
            int last = --this.spCount;
            if (idx != last) {
                this.spX[idx] = this.spX[last];
                this.spY[idx] = this.spY[last];
                this.spZ[idx] = this.spZ[last];
                this.spVx[idx] = this.spVx[last];
                this.spVy[idx] = this.spVy[last];
                this.spVz[idx] = this.spVz[last];
                this.spAge[idx] = this.spAge[last];
                this.spMaxLife[idx] = this.spMaxLife[last];
                this.spColorT[idx] = this.spColorT[last];
                this.spSize[idx] = this.spSize[last];
                this.spSwirl[idx] = this.spSwirl[last];
                this.spBounced[idx] = this.spBounced[last];
                this.spIsEmber[idx] = this.spIsEmber[last];
            }
        }
    }
}
