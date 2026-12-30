package com.magiii.televipnext.features.ui.profile;

import java.util.Arrays;

/**
 * Estimates Telegram account creation timestamps from numeric user IDs using piecewise linear
 * interpolation over a strictly monotonic anchor table (2013-09 through 2026-10), optionally
 * refined with Telegram's official {@code PeerSettings.registration_month} and the account's
 * earliest known profile photo timestamp.
 */
public final class IdDateEstimator {

    public static final int STATUS_BEFORE_MIN = -1;
    public static final int STATUS_ESTIMATED = 0;
    public static final int STATUS_AFTER_MAX = 1;

    /** Earliest plausible Telegram photo epoch (2013-08-01 00:00:00 UTC). */
    public static final long MIN_VALID_PHOTO_EPOCH_SEC = 1375315200L;

    public enum Precision {
        EXACT,
        APPROXIMATE,
        BEFORE,
        AFTER
    }

    public static final class AgeResult {
        public final int status;
        public final long timestampMs;

        public AgeResult(int status, long timestampMs) {
            this.status = status;
            this.timestampMs = timestampMs;
        }
    }

    public static final class CreationDateResult {
        public final Precision precision;
        public final long timestampMs;
        public final String registrationMonth;

        public CreationDateResult(Precision precision, long timestampMs, String registrationMonth) {
            this.precision = precision;
            this.timestampMs = timestampMs;
            this.registrationMonth = registrationMonth;
        }
    }

    private static final long[] ANCHOR_IDS = {
            1000000L, 2768400L, 3812050L, 6256671L,
            11538510L, 15835244L, 38015510L, 44634660L,
            45138208L, 48090808L, 54845230L, 56819867L,
            63263518L, 67887963L, 95308423L, 103204956L,
            110306836L, 115831565L, 122412872L, 124872442L,
            127929226L, 137328945L, 143445125L, 154031662L,
            171720060L, 185121582L, 202697602L, 222021230L,
            267103082L, 278941742L, 285253071L, 294851033L,
            297621225L, 339965214L, 369669040L, 399597034L,
            400169472L, 410389898L, 441431908L, 450622142L,
            501535268L, 554990133L, 570915644L, 588727173L,
            609079265L, 653566559L, 674104294L, 691570069L,
            702964036L, 774723749L, 811577867L, 828150024L,
            870859029L, 918527202L, 959682329L, 1040151903L,
            1050659813L, 1058774950L, 1090298614L, 1120680385L,
            1145856008L, 1232810985L, 1279382482L, 1347952197L,
            1369641142L, 1382531194L, 1383895297L, 1415571066L,
            1457658626L, 1508117271L, 1578805533L, 1654244794L,
            1692464211L, 1701354540L, 1735271901L, 1852794349L,
            1923487741L, 1972424006L, 2030606431L, 2044581014L,
            2131034513L, 5017595749L, 5027173742L, 5045293264L,
            5116585745L, 5146957707L, 5153900870L, 5268253519L,
            5297354132L, 5298352055L, 5386396518L, 5402540458L,
            5406506743L, 5484531148L, 5522076057L, 5573301898L,
            5606996778L, 5683077443L, 5733675610L, 5781628134L,
            5795660441L, 5802242180L, 5841979505L, 5869015726L,
            5983654523L, 6000935213L, 6025903944L, 6046977655L,
            6101607245L, 6182056052L, 6297860552L, 6306077724L,
            6381974945L, 6410601428L, 6514035341L, 6606876583L,
            6670760749L, 6816520459L, 6917626969L, 6988292524L,
            7002435197L, 7041129786L, 7104005138L, 7237054577L,
            7261859206L, 7290497585L, 7402689557L, 7469400000L,
            7490725809L, 7498442200L, 7506858362L, 7531571838L,
            7653413703L, 7833181210L, 7896699448L, 7899152800L,
            7954506288L, 8024789329L, 8135088730L, 8182329770L,
            8188340083L, 8191806759L, 8200159552L, 8200470555L,
            8421781107L, 8474155791L, 8541347308L, 8587904527L,
            8595704446L, 8599316001L, 8609730509L, 8681634807L,
            8725186995L, 8871120834L, 8891356566L, 8975598483L,
            8999436795L, 9167961862L
    };

    private static final long[] ANCHOR_TIMESTAMPS_MS = {
            1380326400000L, 1383242400000L, 1389438765000L, 1389622114000L,
            1391104800000L, 1392897200000L, 1393632000000L, 1396720800000L,
            1399056349000L, 1402769829000L, 1403287200000L, 1410871616000L,
            1414368000000L, 1420140343000L, 1427178976000L, 1433004237000L,
            1433557720000L, 1438283862000L, 1438762718000L, 1439817043000L,
            1442427118000L, 1445440011000L, 1448928000000L, 1450453419000L,
            1456663057000L, 1459675562000L, 1460526171000L, 1465885985000L,
            1472677200000L, 1474010638000L, 1476796195000L, 1479561043000L,
            1481846200000L, 1488633462000L, 1491730330000L, 1496257200000L,
            1501459100000L, 1505075477000L, 1505433600000L, 1509173486000L,
            1518638400000L, 1521187200000L, 1524243558000L, 1528638171000L,
            1530491547000L, 1538714499000L, 1541499142000L, 1541751840000L,
            1544208352000L, 1546844195000L, 1561505668000L, 1561544229000L,
            1563120409000L, 1569136575000L, 1575671309000L, 1577817000000L,
            1579097773000L, 1581734702000L, 1584931886000L, 1585192391000L,
            1586342040000L, 1594169855000L, 1594912037000L, 1598351669000L,
            1600128000000L, 1600188120000L, 1601492400000L, 1605900496000L,
            1607213725000L, 1609887169000L, 1612835654000L, 1613612434000L,
            1615402500000L, 1618444800000L, 1618722360000L, 1623439201000L,
            1627765310000L, 1631669400000L, 1632411140000L, 1634256000000L,
            1634638085000L, 1638309600000L, 1638927000000L, 1642032000000L,
            1645699696000L, 1646106300000L, 1647690809000L, 1647983649000L,
            1648760400000L, 1650709029000L, 1654742184000L, 1656615600000L,
            1657843200000L, 1659340595000L, 1659376872000L, 1660765240000L,
            1663538296000L, 1664361639000L, 1666204919000L, 1666755223000L,
            1667692800000L, 1671821040000L, 1673937759000L, 1674259200000L,
            1679411358000L, 1681554480000L, 1681680600000L, 1683013596000L,
            1684335602000L, 1684628818000L, 1688115560000L, 1690464840000L,
            1693094700000L, 1695276482000L, 1696650760000L, 1701105727000L,
            1702464328000L, 1704112068000L, 1705771414000L, 1710102857000L,
            1712240400000L, 1715485029000L, 1717208814000L, 1722246952000L,
            1723852759000L, 1724393417000L, 1724952259000L, 1726152555000L,
            1729065600000L, 1729604571000L, 1734909030000L, 1735778830000L,
            1738839165000L, 1740146000000L, 1741881600000L, 1743795637000L,
            1745212157000L, 1747619661000L, 1747749054000L, 1750659818000L,
            1751797029000L, 1751920457000L, 1757499075000L, 1760486400000L,
            1760960212000L, 1761567598000L, 1763903336000L, 1764543600000L,
            1765756800000L, 1771985829000L, 1779189498000L, 1782325072000L,
            1785086977000L, 1786591821000L, 1787219798000L, 1787765022000L,
            1789372800000L, 1792022400000L
    };

    private IdDateEstimator() {}

    public static long getMinId() {
        return ANCHOR_IDS[0];
    }

    public static long getMaxId() {
        return ANCHOR_IDS[ANCHOR_IDS.length - 1];
    }

    public static long getMinTimestampMs() {
        return ANCHOR_TIMESTAMPS_MS[0];
    }

    public static long getMaxTimestampMs() {
        return ANCHOR_TIMESTAMPS_MS[ANCHOR_TIMESTAMPS_MS.length - 1];
    }

    public static int getAnchorCount() {
        return ANCHOR_IDS.length;
    }

    static long[] getAnchorIdsForTest() {
        return ANCHOR_IDS.clone();
    }

    static long[] getAnchorTimestampsMsForTest() {
        return ANCHOR_TIMESTAMPS_MS.clone();
    }

    public static AgeResult getDate(long id) {
        long minId = ANCHOR_IDS[0];
        if (id < minId) {
            return new AgeResult(STATUS_BEFORE_MIN, ANCHOR_TIMESTAMPS_MS[0]);
        }
        int lastIdx = ANCHOR_IDS.length - 1;
        long maxId = ANCHOR_IDS[lastIdx];
        if (id > maxId) {
            return new AgeResult(STATUS_AFTER_MAX, ANCHOR_TIMESTAMPS_MS[lastIdx]);
        }

        int idx = Arrays.binarySearch(ANCHOR_IDS, id);
        if (idx >= 0) {
            return new AgeResult(STATUS_ESTIMATED, ANCHOR_TIMESTAMPS_MS[idx]);
        }

        int upperIdx = -idx - 1;
        int lowerIdx = upperIdx - 1;
        long lowerId = ANCHOR_IDS[lowerIdx];
        long upperId = ANCHOR_IDS[upperIdx];
        long lowerTs = ANCHOR_TIMESTAMPS_MS[lowerIdx];
        long upperTs = ANCHOR_TIMESTAMPS_MS[upperIdx];

        double idRatio = (double) (id - lowerId) / (double) (upperId - lowerId);
        long midDate = (long) Math.floor(idRatio * (upperTs - lowerTs) + lowerTs);
        return new AgeResult(STATUS_ESTIMATED, midDate);
    }

    /**
     * Resolves the best available account creation date by prioritizing Telegram's official
     * {@code registration_month} when known, falling back to ID interpolation, and tightening
     * non-exact estimates with the user's earliest profile photo upload timestamp.
     */
    public static CreationDateResult resolveCreationDate(
            long userId, String registrationMonth, long earliestPhotoEpochSec, long nowEpochSec) {
        long regSec = ProfilePeerInfoHelper.parseRegistrationMonthEpochSec(registrationMonth);
        if (regSec > 0L) {
            return new CreationDateResult(Precision.EXACT, regSec * 1000L, registrationMonth.trim());
        }

        AgeResult est = getDate(userId);
        Precision precision;
        if (est.status < 0) {
            precision = Precision.BEFORE;
        } else if (est.status > 0) {
            precision = Precision.AFTER;
        } else {
            precision = Precision.APPROXIMATE;
        }

        long effectiveNowSec = nowEpochSec > 0L ? nowEpochSec : (System.currentTimeMillis() / 1000L);
        if (earliestPhotoEpochSec >= MIN_VALID_PHOTO_EPOCH_SEC
                && earliestPhotoEpochSec <= effectiveNowSec + 86_400L) {
            long photoMs = earliestPhotoEpochSec * 1000L;
            if (photoMs < est.timestampMs) {
                return new CreationDateResult(Precision.BEFORE, photoMs, null);
            }
        }
        return new CreationDateResult(precision, est.timestampMs, null);
    }

    public static CreationDateResult resolveCreationDate(
            long userId, String registrationMonth, long earliestPhotoEpochSec) {
        return resolveCreationDate(userId, registrationMonth, earliestPhotoEpochSec, System.currentTimeMillis() / 1000L);
    }
}
