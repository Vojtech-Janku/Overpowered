package io.github.vojtechjanku.overpowered.progression;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * What earns Aura and what costs it, for the box that explains it on the Aura Farm. The amounts
 * come from {@link Rewards}, so the box is right when one is tuned; the words are the page's.
 */
@RestController
public class AuraController {

    /**
     * One thing that moves Aura, by its source in the ledger. More than one amount means it
     * depends on the difficulty: easy, medium, hard. {@code paidPerDay} is how many pay in a day,
     * null where the thing itself sets the limit.
     */
    public record AuraRule(String code, List<Integer> amounts, Integer paidPerDay) {

        private static AuraRule of(String code, int amount) {
            return new AuraRule(code, List.of(amount), null);
        }
    }

    private static final List<AuraRule> RULES = List.of(
            AuraRule.of("BOSS_DEFEATED", Rewards.BOSS_DEFEATED_AURA),
            AuraRule.of("PERFECT_DAY", Rewards.PERFECT_DAY_AURA),
            AuraRule.of("HABIT_GOAL", Rewards.HABIT_GOAL_AURA),
            AuraRule.of("QUESTLINE", Rewards.QUESTLINE_AURA),
            new AuraRule("WAGER",
                    List.of(Rewards.WAGER_AURA_EASY, Rewards.WAGER_AURA_MEDIUM, Rewards.WAGER_AURA_HARD),
                    Rewards.PAID_WAGERS_PER_DAY),
            AuraRule.of("MISSION", Rewards.MISSION_AURA),
            AuraRule.of("ATONEMENT", Rewards.REFLECTION_AURA),
            new AuraRule("FLEX", List.of(Rewards.FLEX_AURA), Rewards.PAID_FLEXES_PER_DAY),
            AuraRule.of("KUDOS", Rewards.KUDOS_AURA),
            AuraRule.of("PRACTICE", Rewards.PRACTICE_AURA),
            AuraRule.of("QUESTLINE_FAILED", Rewards.QUESTLINE_FAILED_AURA),
            AuraRule.of("MISSED_DAY", Rewards.MISSED_DAY_AURA));

    /** The biggest first; the ones that cost Aura have a negative amount. */
    @GetMapping("/api/aura-rules")
    public List<AuraRule> rules() {
        return RULES;
    }
}
