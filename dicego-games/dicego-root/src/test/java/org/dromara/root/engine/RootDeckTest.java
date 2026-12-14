package org.dromara.root.engine;

import org.dromara.root.domain.vo.RootSnapshotVO;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class RootDeckTest {

    @Test
    void 基础牌库共54张且花色分布与官方一致() {
        RootEngine e = new RootEngine(1L);
        assertEquals(54, e.deckCount());

        Map<String, Integer> bySuit = new HashMap<>();
        int total = 0;
        for (RootCardCatalog.CardDef d : RootCardCatalog.BASE_DECK) {
            bySuit.merge(d.suit(), d.copies(), Integer::sum);
            total += d.copies();
        }
        assertEquals(54, total);
        assertEquals(14, bySuit.get("BIRD"));
        assertEquals(14, bySuit.get("FOX"));
        assertEquals(13, bySuit.get("MOUSE"));
        assertEquals(13, bySuit.get("RABBIT"));
    }

    @Test
    void 三张基础制作卡按官方卡面登记费用与分数() {
        RootCardCatalog.CardDef bake = RootCardCatalog.byKey("card-bakesale");
        assertNotNull(bake);
        assertEquals("RABBIT", bake.suit());
        assertEquals(2, bake.craftCost());
        assertEquals(3, bake.vp());
        assertEquals("SCORE:3", bake.effect());

        RootCardCatalog.CardDef fox = RootCardCatalog.byKey("card-foxfolksteel");
        assertNotNull(fox);
        assertEquals("FOX", fox.suit());
        assertEquals(2, fox.craftCost());
        assertEquals(2, fox.vp());
        assertEquals("ITEM:SWORD", fox.effect());

        RootCardCatalog.CardDef sword = RootCardCatalog.byKey("card-sword");
        assertNotNull(sword);
        assertEquals("MOUSE", sword.suit());
        assertEquals(2, sword.craftCost());
        assertEquals(2, sword.vp());
        assertEquals("ITEM:SWORD", sword.effect());
    }

    @Test
    void 制作费用与效果随快照下发() {
        RootEngine e = new RootEngine(42L);
        e.startGame(java.util.List.of("p1", "p2"));
        RootTestSetup.complete(e, RootTestSetup.seats("p1", "p2"));
        RootSnapshotVO s = e.snapshot("p1", n -> true, n -> false);
        for (RootSnapshotVO.CardVO c : s.myHand()) {
            RootCardCatalog.CardDef def = RootCardCatalog.byKey(c.imageKey());
            assertNotNull(def, c.imageKey());
            assertEquals(def.craftCost(), c.craftCost());
            assertEquals(def.effect(), c.effect());
        }
    }
}
