package com.krovex.client.features.tiers;

/** The tier lists Krovex can ask. The order is the default priority; saved settings use the index, so only append. */
public enum TierList {
    MCTIERS("mctiers", "MCTiers", "MC", true, "https://mctiers.net/api/v2/profile/", true, "https://mctiers.net/api/v2/tests/recent?count=20", 250),
    // NovaTiers only knows the id without dashes: with them it answers 200 with an empty body (= "not on the list")
    NOVATIERS("novatiers", "NovaTiers", "Nova", true, "https://novatiers.com/users/", false, null, 350),
    PVPHQ("pvphq", "PvPHQ", "HQ", true, "https://pvphq.com/api/v1/players/", true, null, 350),
    SUBTIERS("subtiers", "SubTiers", "Sub", false, "https://subtiers.net/api/v2/profile/", true, "https://subtiers.net/api/v2/tests/recent?count=20", 600),
    PVPTIERS("pvptiers", "PvPTiers", "PvP", false, "https://pvptiers.com/api/profile/", false, null, 350);

    public final String key, label, shortName;
    /** Asked without the player changing anything. */
    public final boolean def;
    final String profile;
    final boolean dashes;
    /** The list's newest results, or null when it has no such page. */
    final String recent;
    /** Least time between two questions to this site, ms. */
    final int gap;

    TierList(String key, String label, String shortName, boolean def, String profile, boolean dashes, String recent, int gap) {
        this.key = key;
        this.label = label;
        this.shortName = shortName;
        this.def = def;
        this.profile = profile;
        this.dashes = dashes;
        this.recent = recent;
        this.gap = gap;
    }
}
