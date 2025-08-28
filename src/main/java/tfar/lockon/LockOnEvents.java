package tfar.lockon;

import net.minecraft.world.entity.Entity;
import net.minecraftforge.eventbus.api.Event;

/**
 * 锁定系统相关的事件类
 */
public class LockOnEvents {

    /**
     * 锁定目标事件 - 当玩家首次锁定目标时触发
     */
    public static class LockOnTargetEvent extends Event {
        private final Entity target;

        public LockOnTargetEvent(Entity target) {
            this.target = target;
        }

        public Entity getTarget() {
            return target;
        }
    }

    /**
     * 解锁目标事件 - 当玩家解除锁定时触发
     */
    public static class UnlockTargetEvent extends Event {
        private final Entity previousTarget;

        public UnlockTargetEvent(Entity previousTarget) {
            this.previousTarget = previousTarget;
        }

        public Entity getPreviousTarget() {
            return previousTarget;
        }
    }

    /**
     * 切换目标事件 - 当玩家在锁定状态下切换目标时触发
     */
    public static class SwitchTargetEvent extends Event {
        private final Entity previousTarget;
        private final Entity newTarget;

        public SwitchTargetEvent(Entity previousTarget, Entity newTarget) {
            this.previousTarget = previousTarget;
            this.newTarget = newTarget;
        }

        public Entity getPreviousTarget() {
            return previousTarget;
        }

        public Entity getNewTarget() {
            return newTarget;
        }
    }

    /**
     * 飞行控制模式切换事件 - 当玩家切换飞行控制模式时触发
     */
    public static class FlightControlModeToggleEvent extends Event {
        private final boolean verticalMode;

        public FlightControlModeToggleEvent(boolean verticalMode) {
            this.verticalMode = verticalMode;
        }

        /**
         * @return true表示上下左右模式，false表示前后左右模式
         */
        public boolean isVerticalMode() {
            return verticalMode;
        }
    }

    /**
     * 鼠标移动功能切换事件 - 当玩家切换鼠标移动功能时触发
     */
    public static class MouseMovementToggleEvent extends Event {
        private final boolean enabled;

        public MouseMovementToggleEvent(boolean enabled) {
            this.enabled = enabled;
        }

        public boolean isEnabled() {
            return enabled;
        }
    }
}