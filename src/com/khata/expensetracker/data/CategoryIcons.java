package com.khata.expensetracker.data;

import java.util.Locale;

/** Registry of 42 flat category icon keys, soft muted colors, and smart auto-matching (pure Java). */
public final class CategoryIcons {
    public static final String DEFAULT_ICON = "tag";

    public static final class Spec {
        public final String key;
        public final int accentColor; // tinted cleanly with soft alpha bg on Light & Dark

        Spec(String key, int accentColor) {
            this.key = key;
            this.accentColor = accentColor;
        }
    }

    private static final Spec[] ALL = {
        new Spec("food", 0xFFD97706),
        new Spec("coffee", 0xFFA16207),
        new Spec("grocery", 0xFF65A30D),
        new Spec("snack", 0xFFEA580C),
        new Spec("pizza", 0xFFDC2626),
        new Spec("cake", 0xFFDB2777),
        new Spec("icecream", 0xFFEC4899),
        new Spec("bar", 0xFF9333EA),
        new Spec("kitchen", 0xFF0D9488),
        new Spec("lunch", 0xFFD97706),
        new Spec("plane", 0xFF2563EB),
        new Spec("car", 0xFF3B82F6),
        new Spec("bike", 0xFF0284C7),
        new Spec("bus", 0xFF0EA5E9),
        new Spec("train", 0xFF4F46E5),
        new Spec("fuel", 0xFFDC2626),
        new Spec("ev", 0xFF16A34A),
        new Spec("parking", 0xFF475569),
        new Spec("pin", 0xFFE11D48),
        new Spec("hotel", 0xFF7C3AED),
        new Spec("luggage", 0xFF0284C7),
        new Spec("globe", 0xFF0891B2),
        new Spec("bolt", 0xFFCA8A04),
        new Spec("water", 0xFF0891B2),
        new Spec("wifi", 0xFF4F46E5),
        new Spec("phone", 0xFF0D9488),
        new Spec("home", 0xFF9333EA),
        new Spec("couch", 0xFFA16207),
        new Spec("lamp", 0xFFCA8A04),
        new Spec("laundry", 0xFF0EA5E9),
        new Spec("clean", 0xFF0D9488),
        new Spec("ac", 0xFF0284C7),
        new Spec("flame", 0xFFEA580C),
        new Spec("key", 0xFFCA8A04),
        new Spec("lock", 0xFF475569),
        new Spec("recycle", 0xFF16A34A),
        new Spec("build", 0xFF64748B),
        new Spec("receipt", 0xFF475569),
        new Spec("health", 0xFFE11D48),
        new Spec("hospital", 0xFFDC2626),
        new Spec("pill", 0xFFDB2777),
        new Spec("blood", 0xFFBE123C),
        new Spec("eye", 0xFF0284C7),
        new Spec("spa", 0xFF0D9488),
        new Spec("accessible", 0xFF2563EB),
        new Spec("baby", 0xFFEC4899),
        new Spec("fitness", 0xFF16A34A),
        new Spec("bag", 0xFF9333EA),
        new Spec("shirt", 0xFF7C3AED),
        new Spec("diamond", 0xFF0891B2),
        new Spec("watch", 0xFF475569),
        new Spec("laptop", 0xFF2563EB),
        new Spec("headset", 0xFF4F46E5),
        new Spec("tv", 0xFF334155),
        new Spec("speaker", 0xFF6D28D9),
        new Spec("print", 0xFF64748B),
        new Spec("umbrella", 0xFF0EA5E9),
        new Spec("gamepad", 0xFF7C3AED),
        new Spec("movie", 0xFFC026D3),
        new Spec("music", 0xFFEC4899),
        new Spec("mic", 0xFFE11D48),
        new Spec("ticket", 0xFFD97706),
        new Spec("palette", 0xFF9333EA),
        new Spec("sports", 0xFF059669),
        new Spec("trophy", 0xFFCA8A04),
        new Spec("camera", 0xFF4F46E5),
        new Spec("book", 0xFF0284C7),
        new Spec("school", 0xFF1D4ED8),
        new Spec("badge", 0xFF0F766E),
        new Spec("family", 0xFFEA580C),
        new Spec("gift", 0xFFE11D48),
        new Spec("heart", 0xFFDC2626),
        new Spec("pet", 0xFFA16207),
        new Spec("leaf", 0xFF15803D),
        new Spec("scissors", 0xFFDB2777),
        new Spec("work", 0xFF15803D),
        new Spec("wallet", 0xFF16A34A),
        new Spec("card", 0xFF1D4ED8),
        new Spec("calendar", 0xFF6366F1),
        new Spec("bank", 0xFF0F766E),
        new Spec("savings", 0xFF059669),
        new Spec("chart", 0xFF047857),
        new Spec("refund", 0xFF0D9488),
        new Spec("percent", 0xFFD97706),
        new Spec("tag", 0xFF6B7280)
    };

    private CategoryIcons() {}

    public static Spec[] all() {
        return ALL;
    }

    public static String normalize(String key) {
        if (key == null) return DEFAULT_ICON;
        String clean = key.trim().toLowerCase(Locale.US);
        for (Spec s : ALL) {
            if (s.key.equals(clean)) return s.key;
        }
        return DEFAULT_ICON;
    }

    public static int colorOf(String key) {
        String norm = normalize(key);
        for (Spec s : ALL) {
            if (s.key.equals(norm)) return s.accentColor;
        }
        return 0xFF6B7280;
    }

    public static String guessIcon(String rawName, String type) {
        if (rawName == null || rawName.trim().isEmpty()) {
            return Models.TYPE_INCOME.equals(type) ? "wallet" : DEFAULT_ICON;
        }
        String s = rawName.toLowerCase(Locale.US);
        // Income defaults
        if (has(s, "salary", "payroll", "wage", "talab", "stipend")) return "work";
        if (has(s, "freelance", "client", "remote", "software", "coding", "laptop")) return "laptop";
        if (has(s, "refund", "cashback", "reversal", "return")) return "refund";
        if (has(s, "dividend", "interest", "stock", "share", "sip", "invest", "mutual", "nepse")) return "chart";
        if (has(s, "saving", "emergency", "bachat", "fd", "deposit")) return "savings";
        if (has(s, "bonus", "gift", "dashain", "tihar", "wedding", "bihe", "party")) return "gift";
        if (has(s, "bank", "emi", "loan", "rin")) return "bank";
        if (has(s, "card", "credit", "debit", "atm")) return "card";
        if (has(s, "subscription", "monthly plan", "renewal", "membership")) return "calendar";
        // Food & drink
        if (has(s, "pizza", "domino", "pepperoni")) return "pizza";
        if (has(s, "cake", "bakery", "pastry", "dessert", "sweet")) return "cake";
        if (has(s, "ice cream", "icecream", "gelato")) return "icecream";
        if (has(s, "bar", "beer", "wine", "alcohol", "pub", "cocktail")) return "bar";
        if (has(s, "fridge", "kitchen", "utensil", "cookware")) return "kitchen";
        if (has(s, "tiffin", "lunchbox", "bento")) return "lunch";
        if (has(s, "tea", "coffee", "chiya", "cafe", "drink", "juice")) return "coffee";
        if (has(s, "grocer", "kirana", "tarkari", "veg", "fruit", "milk", "dudh", "ration", "supermarket", "mart")) return "grocery";
        if (has(s, "snack", "khaja", "momo", "burger", "chowmein", "fast food")) return "snack";
        if (has(s, "food", "meal", "lunch", "dinner", "breakfast", "restaurant", "dining", "bhat", "khana")) return "food";
        // Transport
        if (has(s, "train", "metro", "rail")) return "train";
        if (has(s, "ev", "charging", "charger")) return "ev";
        if (has(s, "parking", "park fee")) return "parking";
        if (has(s, "hotel", "lodge", "resort", "stay", "room book")) return "hotel";
        if (has(s, "luggage", "suitcase", "baggage")) return "luggage";
        if (has(s, "flight", "air", "plane", "airport", "ticket")) return "plane";
        if (has(s, "fuel", "petrol", "diesel")) return "fuel";
        if (has(s, "lpg", "cylinder", "cooking gas", "gas")) return "flame";
        if (has(s, "bike", "scooter", "motor", "pathao", "ride")) return "bike";
        if (has(s, "bus", "micro", "tempo", "yatayat", "transit")) return "bus";
        if (has(s, "car", "taxi", "cab", "uber", "indrive", "toll")) return "car";
        if (has(s, "passport", "visa", "abroad", "international")) return "globe";
        if (has(s, "travel", "trip", "tour", "commute", "transport", "yatra")) return "plane";
        // Bills & home
        if (has(s, "electric", "nea", "bijuli", "batti", "power")) return "bolt";
        if (has(s, "water", "pani", "khanepani", "jar")) return "water";
        if (has(s, "wifi", "internet", "broadband", "worldlink", "vianet", "subisu", "dishhome")) return "wifi";
        if (has(s, "phone", "mobile", "recharge", "topup", "top-up", "ntc", "ncell", "sim", "data")) return "phone";
        if (has(s, "furniture", "sofa", "couch", "chair", "table", "bed")) return "couch";
        if (has(s, "lamp", "bulb", "light")) return "lamp";
        if (has(s, "laundry", "wash", "dhobi", "detergent")) return "laundry";
        if (has(s, "clean", "broom", "mop", "housekeeping")) return "clean";
        if (has(s, "ac ", "air cond", "heater", "fan", "winter")) return "ac";
        if (has(s, "lock", "security", "cctv", "insurance")) return "lock";
        if (has(s, "key", "locksmith")) return "key";
        if (has(s, "trash", "garbage", "waste", "recycl")) return "recycle";
        if (has(s, "rent", "bhada", "home", "house", "ghar", "hostel", "room", "flat")) return "home";
        if (has(s, "repair", "maint", "plumber", "electrician", "mechanic", "hardware", "fix")) return "build";
        if (has(s, "bill", "utility", "invoice", "fee")) return "receipt";
        // Health & personal
        if (has(s, "hospital", "emergency", "surgery")) return "hospital";
        if (has(s, "medicine", "pharmacy", "drug", "dawai", "tablet")) return "pill";
        if (has(s, "blood", "pathology", "test", "lab")) return "blood";
        if (has(s, "eye", "glass", "optical", "lens", "vision")) return "eye";
        if (has(s, "spa", "massage", "yoga", "wellness")) return "spa";
        if (has(s, "baby", "diaper", "kid", "child")) return "baby";
        if (has(s, "gym", "fitness", "workout", "protein")) return "fitness";
        if (has(s, "health", "doctor", "clinic", "dental", "medical", "checkup")) return "health";
        if (has(s, "salon", "hair", "barber", "beauty", "groom", "makeup", "skincare")) return "scissors";
        // Shopping & tech
        if (has(s, "jewel", "gold", "silver", "diamond", "ring")) return "diamond";
        if (has(s, "watch", "smartwatch", "clock")) return "watch";
        if (has(s, "headphone", "earbud", "airpod", "headset")) return "headset";
        if (has(s, "tv", "television", "monitor", "screen")) return "tv";
        if (has(s, "speaker", "bluetooth", "sound")) return "speaker";
        if (has(s, "print", "xerox", "photocopy", "ink")) return "print";
        if (has(s, "umbrella", "rain", "monsoon")) return "umbrella";
        if (has(s, "cloth", "shirt", "shoe", "fashion", "kapada", "dress", "pant", "jutta")) return "shirt";
        if (has(s, "shop", "daraz", "mall", "store", "buy", "purchase", "amazon")) return "bag";
        // Fun & life
        if (has(s, "game", "gaming", "steam", "ps5", "pubg", "hobby", "hobbies")) return "gamepad";
        if (has(s, "movie", "cinema", "qfx", "netflix", "film", "show")) return "movie";
        if (has(s, "mic", "podcast", "karaoke", "voice")) return "mic";
        if (has(s, "music", "spotify", "concert", "guitar", "audio")) return "music";
        if (has(s, "ticket", "event", "pass", "entry fee")) return "ticket";
        if (has(s, "art", "paint", "draw", "design", "craft")) return "palette";
        if (has(s, "sport", "football", "cricket", "futsal", "badminton")) return "sports";
        if (has(s, "prize", "award", "trophy", "win")) return "trophy";
        if (has(s, "camera", "photo", "video")) return "camera";
        if (has(s, "garden", "plant", "flower", "seed", "farm")) return "leaf";
        if (has(s, "id ", "license", "citizenship", "badge", "document")) return "badge";
        // Education, family, charity, misc
        if (has(s, "book", "novel", "read", "stationery", "note")) return "book";
        if (has(s, "school", "college", "tuition", "exam", "course", "study", "padhai", "education")) return "school";
        if (has(s, "family", "parent", "mom", "dad", "kid", "baby", "home support")) return "family";
        if (has(s, "charity", "donate", "help", "care", "puja", "temple")) return "heart";
        if (has(s, "pet", "dog", "cat", "vet")) return "pet";
        if (has(s, "tax", "discount", "offer", "fine", "vat", "percent")) return "percent";
        if (has(s, "wallet", "cash", "pocket", "allowance", "kharcha")) return "wallet";
        return Models.TYPE_INCOME.equals(type) ? "wallet" : DEFAULT_ICON;
    }

    private static boolean has(String haystack, String... terms) {
        for (String t : terms) {
            if (haystack.contains(t)) return true;
        }
        return false;
    }
}
