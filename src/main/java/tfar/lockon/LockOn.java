package tfar.lockon;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig.Type;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import org.apache.commons.lang3.tuple.Pair;

// The value here should match an entry in the META-INF/mods.toml file
@Mod(LockOn.MODID)
public class LockOn {
    // Directly reference a log4j logger.

    public static final String MODID = "lockon";

    public LockOn() {
        ModLoadingContext.get().registerConfig(Type.CLIENT, CLIENT_SPEC);
        if (FMLEnvironment.dist == Dist.CLIENT) {
            FMLJavaModLoadingContext.get().getModEventBus().addListener(LockOnHandler::client);
            FMLJavaModLoadingContext.get().getModEventBus().addListener(LockOnHandler::keyBind);
        }
    }

    public static final ClientConfig CLIENT;
    public static final ForgeConfigSpec CLIENT_SPEC;

    static {
        final Pair<ClientConfig, ForgeConfigSpec> specPair = new ForgeConfigSpec.Builder().configure(ClientConfig::new);
        CLIENT_SPEC = specPair.getRight();
        CLIENT = specPair.getLeft();
    }

    public static class ClientConfig {
        // 渲染相关配置
        public static ForgeConfigSpec.BooleanValue renderIcons;
        public static ForgeConfigSpec.ConfigValue<? extends String> color;
        public static ForgeConfigSpec.DoubleValue width;
        public static ForgeConfigSpec.DoubleValue height;
        public static ForgeConfigSpec.IntValue range;

        // 距离检测配置
        public static ForgeConfigSpec.DoubleValue minDistance;

        // 地面移动配置
        public static ForgeConfigSpec.DoubleValue groundSpeedMultiplier;
        public static ForgeConfigSpec.DoubleValue groundSensitivity;
        public static ForgeConfigSpec.DoubleValue groundMovementScale;

        // 飞行移动配置
        public static ForgeConfigSpec.DoubleValue flyingSpeedMultiplier;
        public static ForgeConfigSpec.DoubleValue flyingSensitivity;
        public static ForgeConfigSpec.DoubleValue flyingMovementScale;
        public static ForgeConfigSpec.DoubleValue flyingDamping;
        public static ForgeConfigSpec.BooleanValue sphericalFlyingVerticalMovement;
        public static ForgeConfigSpec.BooleanValue maintainLockOnDistance;

        // 锁定目标配置
        public static ForgeConfigSpec.BooleanValue enableDistanceCheck;
        public static ForgeConfigSpec.BooleanValue lockOnAllEntities;
        public static ForgeConfigSpec.BooleanValue enableMouseMovement;
        public static ForgeConfigSpec.BooleanValue requireLineOfSight;
        public static ForgeConfigSpec.DoubleValue maxAngle;

        // 平滑视角配置
        public static ForgeConfigSpec.DoubleValue viewSmoothness;
        public static ForgeConfigSpec.DoubleValue maxTurnSpeed;
        public static ForgeConfigSpec.BooleanValue enableSmoothLookAt;

        // 新增：飞行控制模式配置
        public static ForgeConfigSpec.BooleanValue defaultFlyingVerticalMode;

        // 新增：按键功能配置
        public static ForgeConfigSpec.BooleanValue enableFlightControlToggle;
        public static ForgeConfigSpec.BooleanValue enableMouseMovementToggle;

        public ClientConfig(ForgeConfigSpec.Builder builder) {
            // 渲染设置
            builder.push("rendering");
            renderIcons = builder
                    .comment("Render the lock on icon around the targeted enemy")
                    .define("render_icon", true);
            color = builder
                    .comment("Color of lock on, #AARRGGBB format")
                    .define("color", "#FFFFFF00");
            width = builder
                    .comment("Width of triangle")
                    .defineInRange("width", 1.0, 0.0, 10.0);
            height = builder
                    .comment("Height of triangle")
                    .defineInRange("height", 0.25, 0.0, 10.0);
            builder.pop();

            // 锁定设置
            builder.push("lock_on");
            range = builder
                    .comment("Lock on range")
                    .defineInRange("range", 16, 1, 100);
            minDistance = builder
                    .comment("Minimum distance to maintain lock (blocks)")
                    .defineInRange("min_distance", 2.0, 0.5, 10.0);
            enableDistanceCheck = builder
                    .comment("Enable automatic unlock when too close to target")
                    .define("enable_distance_check", true);
            lockOnAllEntities = builder
                    .comment("Allow locking on to all living entities (not just enemies)")
                    .define("lock_on_all_entities", true);
            enableMouseMovement = builder
                    .comment("Enable mouse movement conversion during lock-on")
                    .define("enable_mouse_movement", true);
            requireLineOfSight = builder
                    .comment("Require line of sight to lock onto targets")
                    .define("require_line_of_sight", true);
            maxAngle = builder
                    .comment("Maximum angle (in degrees) from center of view to lock onto targets")
                    .defineInRange("max_angle", 45.0, 10.0, 180.0);
            builder.pop();

            // 平滑视角设置
            builder.push("smooth_camera");
            enableSmoothLookAt = builder
                    .comment("Enable smooth camera movement when locked on")
                    .define("enable_smooth_look_at", true);
            viewSmoothness = builder
                    .comment("Camera smoothness factor (lower = smoother but slower response)")
                    .defineInRange("view_smoothness", 0.5, 0.01, 1.0);
            maxTurnSpeed = builder
                    .comment("Maximum camera turn speed per tick (degrees)")
                    .defineInRange("max_turn_speed", 15.0, 1.0, 360.0);
            builder.pop();

            // 地面移动设置
            builder.push("ground_movement");
            groundSpeedMultiplier = builder
                    .comment("Speed multiplier for ground movement (relative to flying speed)")
                    .defineInRange("ground_speed_multiplier", 2.0, 0.1, 10.0);
            groundSensitivity = builder
                    .comment("Mouse sensitivity for ground movement")
                    .defineInRange("ground_sensitivity", 0.15, 0.01, 1.0);
            groundMovementScale = builder
                    .comment("Movement scale factor for ground movement")
                    .defineInRange("ground_movement_scale", 1, 0.01, 10.0);
            builder.pop();

            // 飞行移动设置
            builder.push("flying_movement");
            flyingSpeedMultiplier = builder
                    .comment("Speed multiplier for flying movement (relative to flying speed)")
                    .defineInRange("flying_speed_multiplier", 5, 0.1, 100.0);
            flyingSensitivity = builder
                    .comment("Mouse sensitivity for flying movement")
                    .defineInRange("flying_sensitivity", 0.2, 0.01, 1.0);
            flyingMovementScale = builder
                    .comment("Movement scale factor for flying movement")
                    .defineInRange("flying_movement_scale", 1, 0.01, 10.0);
            flyingDamping = builder
                    .comment("Damping factor for flying movement (reduces inertia, lower = less inertia)")
                    .defineInRange("flying_damping", 0.1, 0.01, 1.0);
            defaultFlyingVerticalMode = builder
                    .comment("Default flying control mode: true = Up/Down + Left/Right, false = Forward/Back + Left/Right")
                    .define("default_flying_vertical_mode", true);
            sphericalFlyingVerticalMovement = builder
                    .comment("When flying in Up/Down + Left/Right mode, move along a sphere around the locked target instead of the world Y axis")
                    .define("spherical_flying_vertical_movement", false);
            maintainLockOnDistance = builder
                    .comment("Maintain the recorded straight-line distance to the locked target while mouse movement is used without WASD input")
                    .define("maintain_lock_on_distance", true);
            builder.pop();

            // 按键功能设置
            builder.push("keybind_features");
            enableFlightControlToggle = builder
                    .comment("Enable R key to toggle flying control mode during lock-on")
                    .define("enable_flight_control_toggle", true);
            enableMouseMovementToggle = builder
                    .comment("Enable T key to quickly toggle mouse movement functionality")
                    .define("enable_mouse_movement_toggle", true);
            builder.pop();
        }
    }
}
