package com.gradientnick.musiczone.client.zone;

import com.gradientnick.musiczone.client.Lang;
import com.gradientnick.musiczone.client.ZoneMusicClient;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;

/**
 * 막대기 지팡이. 켜져 있을 때 막대기를 들고 블록을 왼쪽 클릭하면 pos1, 오른쪽 클릭하면 pos2.
 * 클라이언트에서 이벤트를 가로채 서버로 패킷을 보내지 않으므로 블록이 부서지거나 상호작용되지 않는다.
 */
public final class SelectionWand {
    public static final Item WAND_ITEM = Items.STICK;

    private final ZoneMusicClient mod;
    private BlockPos lastAttack;

    public SelectionWand(ZoneMusicClient mod) {
        this.mod = mod;
    }

    public void register() {
        AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> {
            if (!isWanding(player.getMainHandStack().getItem(), hand)) return ActionResult.PASS;
            // 왼쪽 클릭은 누르고 있는 동안 매 틱 들어오므로 같은 블록이면 한 번만
            if (!pos.equals(lastAttack)) {
                lastAttack = pos.toImmutable();
                mod.pos1 = lastAttack;
                announce(1, pos);
            }
            return ActionResult.FAIL;
        });
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (!isWanding(player.getMainHandStack().getItem(), hand)) return ActionResult.PASS;
            mod.pos2 = hit.getBlockPos().toImmutable();
            announce(2, mod.pos2);
            return ActionResult.FAIL;
        });
    }

    private boolean isWanding(Item held, Hand hand) {
        return hand == Hand.MAIN_HAND && mod.settings().wandEnabled && held == WAND_ITEM;
    }

    private void announce(int which, BlockPos pos) {
        String hint = (mod.pos1 != null && mod.pos2 != null) ? "  → " + Lang.t("hint.create") : "";
        ZoneMusicClient.chat("pos" + which + " = " + pos.toShortString() + hint);
    }
}
