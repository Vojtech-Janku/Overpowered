package io.github.vojtechjanku.overpowered.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

import org.junit.jupiter.api.Test;

/**
 * Which day it is for a player: it ends at the hour they chose, in their time zone, and a change
 * starts with their next day. So no change brings a day back that is over, or cuts today short.
 */
class PlayerDayTest {

    private static final ZoneId PRAGUE = ZoneId.of("Europe/Prague");
    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
    private static final ZoneId TOKYO = ZoneId.of("Asia/Tokyo");
    private static final ZoneId HONOLULU = ZoneId.of("Pacific/Honolulu");

    private final AppUser player = playerFrom("2026-12-01T10:00", PRAGUE);

    @Test
    void theDayEndsAtMidnightByDefault() {
        assertThat(today("2026-12-10T23:59", PRAGUE)).isEqualTo("2026-12-10");
        assertThat(today("2026-12-11T00:00", PRAGUE)).isEqualTo("2026-12-11");
        assertThat(player.getDayEndsAt()).isZero();
    }

    @Test
    void aLaterEndStartsWithTheNextDay() {
        player.changeDay(PRAGUE, 3, at("2026-12-10T20:00", PRAGUE));

        // The day it was chosen ends as it was going to, and the next one is the first longer one.
        assertThat(today("2026-12-10T23:59", PRAGUE)).isEqualTo("2026-12-10");
        assertThat(today("2026-12-11T00:00", PRAGUE)).isEqualTo("2026-12-11");
        assertThat(today("2026-12-12T02:59", PRAGUE)).isEqualTo("2026-12-11");
        assertThat(today("2026-12-12T03:00", PRAGUE)).isEqualTo("2026-12-12");
        assertThat(today("2026-12-13T02:59", PRAGUE)).isEqualTo("2026-12-12");
    }

    /** For who goes to bed early: from ten in the evening it is already tomorrow. */
    @Test
    void anEndBeforeMidnightStartsTheNextDayTheSameEvening() {
        player.changeDay(PRAGUE, -2, at("2026-12-10T20:00", PRAGUE));

        // The day it was chosen still lasts until midnight, and the next one is the first shorter one.
        assertThat(today("2026-12-10T23:59", PRAGUE)).isEqualTo("2026-12-10");
        assertThat(today("2026-12-11T00:00", PRAGUE)).isEqualTo("2026-12-11");
        assertThat(today("2026-12-11T21:59", PRAGUE)).isEqualTo("2026-12-11");
        assertThat(today("2026-12-11T22:00", PRAGUE)).isEqualTo("2026-12-12");
        assertThat(today("2026-12-12T21:59", PRAGUE)).isEqualTo("2026-12-12");
    }

    @Test
    void fromAnEndBeforeMidnightToOneAfterItNoDayComesTwice() {
        player.changeDay(PRAGUE, -2, at("2026-12-05T12:00", PRAGUE));
        // Eleven in the evening of the 10th is already the 11th, which ends as it was going to.
        player.changeDay(PRAGUE, 4, at("2026-12-10T23:00", PRAGUE));

        assertThat(today("2026-12-10T23:01", PRAGUE)).isEqualTo("2026-12-11");
        assertThat(today("2026-12-11T21:59", PRAGUE)).isEqualTo("2026-12-11");
        assertThat(today("2026-12-11T22:00", PRAGUE)).isEqualTo("2026-12-12");
        assertThat(today("2026-12-13T03:59", PRAGUE)).isEqualTo("2026-12-12");
        assertThat(today("2026-12-13T04:00", PRAGUE)).isEqualTo("2026-12-13");
    }

    @Test
    void aLaterEndDoesNotBringYesterdayBack() {
        // Half an hour late: by the new end it would still be the 10th.
        player.changeDay(PRAGUE, 4, at("2026-12-11T00:30", PRAGUE));

        assertThat(today("2026-12-11T00:31", PRAGUE)).isEqualTo("2026-12-11");
        assertThat(today("2026-12-12T00:00", PRAGUE)).isEqualTo("2026-12-12");
        assertThat(today("2026-12-13T03:59", PRAGUE)).isEqualTo("2026-12-12");
        assertThat(today("2026-12-13T04:00", PRAGUE)).isEqualTo("2026-12-13");
    }

    @Test
    void anEarlierEndDoesNotCutTodayShort() {
        player.changeDay(PRAGUE, 3, at("2026-12-05T12:00", PRAGUE));
        player.changeDay(PRAGUE, 0, at("2026-12-11T01:00", PRAGUE));

        assertThat(today("2026-12-11T02:59", PRAGUE)).isEqualTo("2026-12-10");
        assertThat(today("2026-12-11T03:00", PRAGUE)).isEqualTo("2026-12-11");
        assertThat(today("2026-12-12T00:00", PRAGUE)).isEqualTo("2026-12-12");
    }

    @Test
    void changingOnesMindTheSameDayMovesNothing() {
        player.changeDay(PRAGUE, 4, at("2026-12-10T20:00", PRAGUE));
        player.changeDay(PRAGUE, 2, at("2026-12-10T21:00", PRAGUE));
        player.changeDay(PRAGUE, 0, at("2026-12-10T22:00", PRAGUE));

        assertThat(today("2026-12-10T23:59", PRAGUE)).isEqualTo("2026-12-10");
        assertThat(today("2026-12-11T00:00", PRAGUE)).isEqualTo("2026-12-11");
        assertThat(today("2026-12-12T00:00", PRAGUE)).isEqualTo("2026-12-12");
    }

    @Test
    void aMoveWestMakesOneDayLonger() {
        player.changeDay(NEW_YORK, 0, at("2026-12-10T20:00", PRAGUE));

        assertThat(today("2026-12-10T23:59", PRAGUE)).isEqualTo("2026-12-10");
        assertThat(today("2026-12-11T00:00", PRAGUE)).isEqualTo("2026-12-11");
        assertThat(today("2026-12-11T23:59", NEW_YORK)).isEqualTo("2026-12-11");
        assertThat(today("2026-12-12T00:00", NEW_YORK)).isEqualTo("2026-12-12");
    }

    @Test
    void aMoveEastMakesOneDayShorter() {
        player.changeDay(TOKYO, 0, at("2026-12-10T20:00", PRAGUE));

        // Midnight in Prague is eight in the morning in Tokyo.
        assertThat(today("2026-12-11T07:59", TOKYO)).isEqualTo("2026-12-10");
        assertThat(today("2026-12-11T08:00", TOKYO)).isEqualTo("2026-12-11");
        assertThat(today("2026-12-12T00:00", TOKYO)).isEqualTo("2026-12-12");
    }

    @Test
    void noDayEverComesTwiceWhateverIsChosen() {
        ZoneId[] zones = {PRAGUE, HONOLULU, TOKYO, NEW_YORK};
        Instant now = instant("2026-12-10T12:00", PRAGUE);
        LocalDate last = player.today(clock(now));
        for (int i = 0; i < 400; i++) {
            if (i % 5 == 0) {
                player.changeDay(zones[i / 5 % zones.length], i % 7 - 2, clock(now));
                assertThat(player.today(clock(now))).as("a change keeps today").isEqualTo(last);
            }
            now = now.plusSeconds(3 * 60 * 60);
            LocalDate today = player.today(clock(now));
            assertThat(today).isAfterOrEqualTo(last);
            last = today;
        }
    }

    @Test
    void theDayTheClocksChangeStillEndsAtTheChosenHour() {
        player.changeDay(PRAGUE, 2, at("2027-03-01T12:00", PRAGUE));

        // On 28 March two o'clock is skipped: the clock goes from 1:59 to 3:00.
        assertThat(player.today(clock(Instant.parse("2027-03-28T00:59:59Z")))).isEqualTo("2027-03-27");
        assertThat(player.today(clock(Instant.parse("2027-03-28T01:00:00Z")))).isEqualTo("2027-03-28");
    }

    @Test
    void theGameCountsItsDaysFromTheFirstOneWhateverTheZone() {
        // In Prague it was still the 1st; in Tokyo already the 2nd.
        AppUser evening = playerFrom("2026-12-01T20:00", PRAGUE);
        assertThat(evening.dayNumber(LocalDate.parse("2026-12-03"))).isEqualTo(3);
        evening.changeDay(TOKYO, 0, at("2026-12-03T10:00", PRAGUE));
        assertThat(evening.dayNumber(LocalDate.parse("2026-12-03"))).isEqualTo(3);
    }

    private static AppUser playerFrom(String local, ZoneId zone) {
        return new AppUser("ada", "hash", "Ada", zone, instant(local, zone), "BARD");
    }

    private LocalDate today(String local, ZoneId zone) {
        return player.today(at(local, zone));
    }

    private static Clock at(String local, ZoneId zone) {
        return clock(instant(local, zone));
    }

    private static Clock clock(Instant now) {
        return Clock.fixed(now, ZoneId.of("UTC"));
    }

    private static Instant instant(String local, ZoneId zone) {
        return LocalDateTime.parse(local).atZone(zone).toInstant();
    }
}
