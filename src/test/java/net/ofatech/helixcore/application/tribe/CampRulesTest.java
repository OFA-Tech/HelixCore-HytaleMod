package net.ofatech.helixcore.application.tribe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.util.ArrayList;
import java.util.List;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.helixcore.domain.model.tribe.Camp;
import net.ofatech.helixcore.domain.model.tribe.CampRule;
import org.junit.jupiter.api.Test;

class CampRulesTest {

    private static final BlockSpot SPOT = new BlockSpot("default", 1, 2, 3);

    private final List<String> logged = new ArrayList<>();
    private final CampRules rules = new CampRules((what, error) -> logged.add(what));

    @Test
    void aModMayRefuseATownAndOneThatThrowsRefuses() {
        Camp camp = Camp.founded(java.util.UUID.randomUUID(), "trork", "trork", SPOT);
        assertThat(rules.mayBecomeTown(camp)).isTrue();

        rules.add(new CampRule() {
            @Override
            public boolean mayBecomeTown(Camp asked) {
                throw new IllegalStateException("mod");
            }
        });

        assertThat(rules.mayBecomeTown(camp)).isFalse();
    }

    @Test
    void oneModsNoIsEnoughUntilItLeaves() {
        rules.add(new CampRule() {});
        var no = rules.add(new CampRule() {
            @Override
            public boolean mayFound(String kind, BlockSpot centre) {
                return false;
            }
        });
        assertThat(rules.mayFound("trork", SPOT)).isFalse();
        assertThat(rules.mayFell(null, SPOT)).isTrue();

        no.close();
        assertThat(rules.mayFound("trork", SPOT)).isTrue();
    }

    @Test
    void aRuleThatThrowsRefusesAndIsLoggedOnce() {
        rules.add(new CampRule() {
            @Override
            public boolean mayFound(String kind, BlockSpot centre) {
                throw new IllegalStateException("mod");
            }
        });

        assertThatCode(() -> {
                    assertThat(rules.mayFound("trork", SPOT)).isFalse();
                    assertThat(rules.mayFound("trork", SPOT)).isFalse();
                })
                .doesNotThrowAnyException();
        assertThat(logged).hasSize(1);
    }

    @Test
    void aFailedRuleIsNoAnswerForAFoundingButAnotherModsNoStillIs() {
        rules.add(new CampRule() {
            @Override
            public boolean mayFound(String kind, BlockSpot centre) {
                throw new IllegalStateException("mod");
            }
        });
        assertThat(rules.founding("trork", SPOT)).isEmpty();

        rules.add(new CampRule() {
            @Override
            public boolean mayFound(String kind, BlockSpot centre) {
                return false;
            }
        });
        assertThat(rules.founding("trork", SPOT)).contains(false);
    }
}
