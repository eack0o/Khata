package com.khata.expensetracker.data;

import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;

/**
 * Pure-Java backend classifier mapping expense category names (English + Romanized Nepali)
 * to 50/30/20 budget buckets: "needs", "wants", or "savings".
 * Longest phrase match wins so specific terms override generic ones
 * (e.g. "health insurance" -> needs, "life insurance" -> savings).
 */
public final class CategoryBuckets {
    private static final class Rule {
        final String phrase;
        final String bucket;

        Rule(String phrase, String bucket) {
            this.phrase = phrase;
            this.bucket = bucket;
        }
    }

    private static final Rule[] RULES = buildRules();

    private CategoryBuckets() {}

    public static String normalizeBucket(String raw, String fallbackName) {
        if (Models.BUCKET_NEEDS.equals(raw)
                || Models.BUCKET_WANTS.equals(raw)
                || Models.BUCKET_SAVINGS.equals(raw)) {
            return raw;
        }
        return classify(fallbackName);
    }

    public static String classify(String categoryName) {
        if (categoryName == null) return Models.BUCKET_WANTS;
        String clean = categoryName.toLowerCase(Locale.US)
                .replaceAll("[^a-z0-9]+", " ")
                .trim();
        if (clean.isEmpty()) return Models.BUCKET_WANTS;
        String padded = " " + clean + " ";

        for (Rule r : RULES) {
            if (padded.contains(" " + r.phrase + " ")) {
                return r.bucket;
            }
        }
        // Fallback substring pass for compound words typed without spaces (e.g. "roomrent", "bikenepal").
        for (Rule r : RULES) {
            if (r.phrase.length() >= 4 && clean.contains(r.phrase)) {
                return r.bucket;
            }
        }
        return Models.BUCKET_WANTS;
    }

    private static Rule[] buildRules() {
        String[] needs = {
            // Housing & Rent
            "house rent", "room rent", "flat rent", "home rent", "hostel fee", "rent", "bhada",
            "room", "flat", "apartment", "hostel", "pg", "housing", "mortgage", "lease",
            "home maintenance", "house repair", "maintenance", "repair", "plumber", "plumbing",
            "electrician", "carpenter", "hardware repair", "painting", "gas cylinder", "cooking gas",
            "gas", "cylinder", "lpg", "kerosene", "firewood", "water tank", "sewage", "sanitation",
            "garbage fee", "fohor", "waste",

            // Essential Groceries & Daily Meals (snacks intentionally in wants)
            "food", "grocery", "groceries", "kirana", "ration", "supermarket", "departmental",
            "bhatbhateni", "bigmart", "salesberry", "vegetable", "vegetables", "tarkari",
            "fruit", "fruits", "falful", "milk", "dudh", "curd", "dahi", "paneer", "egg", "eggs",
            "anda", "meat", "masu", "chicken", "mutton", "buff", "fish", "machha", "rice", "chamal",
            "dal", "lentil", "lentils", "flour", "aata", "pitho", "oil", "tel", "ghee", "ghiu",
            "spice", "spices", "masala", "salt", "nun", "sugar", "chini", "bread", "pauroti",
            "meal", "meals", "khana", "bhat", "dal bhat", "lunch", "dinner", "breakfast", "tiffin",
            "canteen", "mess", "drinking water", "water jar", "jar water", "mineral water", "water",

            // Bills, Utilities & Mandatory Government Fees
            "electricity bill", "electric bill", "water bill", "internet bill", "wifi bill",
            "mobile bill", "phone bill", "utility bill", "bill", "bills", "electricity", "bijuli",
            "nea", "khanepani", "internet", "wifi", "broadband", "fiber", "ftth", "worldlink",
            "vianet", "subisu", "classic tech", "cg net", "dishhome", "nt fiber", "ntc", "ncell",
            "smart cell", "mobile recharge", "phone recharge", "topup", "top up", "recharge",
            "data pack", "voice pack", "sim", "utility", "utilities", "cable tv", "tax", "taxes",
            "income tax", "property tax", "kar", "vat", "renewal", "license", "driving license",
            "passport", "citizenship", "nagarikta", "pan", "registration", "government fee", "fine",
            "challan", "penalty", "courier", "postage", "stamp", "notary", "legal", "lawyer",

            // Transport & Daily Commute
            "travel", "transport", "transportation", "commute", "fare", "bus", "bus fare",
            "bus ticket", "micro", "microbus", "tempo", "safa tempo", "yatayat", "public transport",
            "local bus", "night bus", "pathao", "indrive", "tootle", "yango", "taxi", "cab", "ride",
            "fuel", "petrol", "diesel", "ev charge", "charging", "engine oil", "mobil",
            "bike servicing", "scooter servicing", "car servicing", "servicing", "service",
            "bike repair", "puncture", "tyre", "tire", "brake", "battery", "spare parts",
            "parking", "toll", "bluebook", "billbook", "vehicle tax", "auto", "rickshaw",

            // Health, Medical & Essential Insurance
            "health insurance", "medical insurance", "health", "medical", "medicine", "medicines",
            "ausadhi", "dawai", "pharmacy", "hospital", "clinic", "nursing home", "doctor",
            "consultation", "checkup", "lab test", "blood test", "xray", "x ray", "mri", "ct scan",
            "scan", "ultrasound", "dental", "dentist", "eye", "optical", "glasses", "spectacles",
            "lens", "therapy", "physio", "surgery", "vaccination", "vaccine", "ambulance",
            "sanitary", "pad", "pads", "hygiene", "first aid", "mask", "sanitizer",

            // Education & Work Essentials
            "education", "school", "school fee", "college", "college fee", "university", "tuition",
            "admission", "exam fee", "exam", "semester", "course", "training", "workshop",
            "certification", "book", "books", "textbook", "notebook", "copy", "stationery", "pen",
            "pencil", "printing", "photocopy", "xerox", "typing", "uniform", "library",
            "office supplies", "work tool", "software license", "domain", "hosting",

            // Family, Household & Essentials
            "family", "family support", "parents", "ama", "buwa", "mom", "dad", "home", "ghar",
            "ghar kharcha", "remittance", "child", "kids", "baby", "infant", "diaper", "formula",
            "babysitter", "daycare", "maid", "helper", "household", "home supplies", "detergent",
            "soap", "sabun", "shampoo", "toothpaste", "brush", "broom", "mop", "cleaning",
            "laundry", "dhobi", "ironing", "dry clean", "pest control", "emergency repair",
            "minimum emi", "loan emi", "emi", "interest payment", "bank charge"
        };

        String[] wants = {
            // Snacks, Cafes, Dining Out & Nightlife (explicitly Wants)
            "snack", "snacks", "khaja", "street food", "fast food", "junk food", "chips",
            "biscuit", "biscuits", "chocolate", "candy", "sweets", "mithai", "ice cream", "gelato",
            "dessert", "cake", "pastry", "bakery", "donut", "momo", "chowmein", "sekuwa", "chatpate",
            "panipuri", "samosa", "burger", "pizza", "pasta", "fries", "sandwich", "roll", "sushi",
            "ramen", "bbq", "buffet", "brunch", "dining out", "eating out", "eat out", "takeout",
            "delivery", "foodmandu", "bhoj", "pathao food", "restaurant", "restro", "cafe",
            "coffee", "latte", "espresso", "boba", "bubble tea", "tea", "chiya", "cold drink",
            "soda", "juice", "smoothie", "shake", "bar", "pub", "clubbing", "lounge", "nightlife",
            "alcohol", "beer", "wine", "whisky", "whiskey", "vodka", "rum", "liquor", "raksi",
            "cigarette", "smoke", "vape", "shisha", "hookah", "party", "hangout", "date",

            // Shopping, Fashion & Tech Upgrades
            "shopping", "shop", "clothes", "clothing", "kapada", "dress", "shirt", "tshirt",
            "jeans", "pant", "pants", "trouser", "jacket", "hoodie", "coat", "sweater", "sari",
            "kurtha", "kurta", "shoes", "jutta", "sneakers", "sandal", "slippers", "boots",
            "fashion", "boutique", "tailor", "bag", "backpack", "wallet", "belt", "cap", "hat",
            "sunglasses", "watch", "smartwatch", "jewelry", "jewellery", "ornament", "accessory",
            "accessories", "daraz", "sastodeal", "hamrobazar", "mall", "market", "cosmetics",
            "makeup", "skincare", "serum", "cream", "lotion", "perfume", "fragrance", "deodorant",
            "gadget", "gadgets", "electronics", "new phone", "iphone", "laptop", "tablet", "ipad",
            "headphones", "earphone", "earphones", "earbuds", "airpods", "speaker", "charger",
            "powerbank", "cable", "phone case", "cover", "screen guard", "keyboard", "mouse",
            "monitor", "furniture", "decor", "decoration", "home decor", "curtain", "plant", "plants",
            "online order", "impulse", "luxury",

            // Entertainment, Sports & Hobbies
            "hobby", "hobbies", "entertainment", "movie", "movies", "cinema", "qfx", "fcube",
            "big movies", "film", "theater", "theatre", "concert", "show", "live music", "festival",
            "fair", "mela", "exhibition", "amusement", "park", "bowling", "pool", "snooker",
            "music", "guitar", "piano", "instrument", "art", "drawing", "craft", "novel", "comic",
            "manga", "magazine", "sport", "sports", "gym", "fitness", "workout", "yoga", "zumba",
            "futsal", "turf", "football", "cricket", "badminton", "basketball", "swimming", "swim",
            "club", "membership", "camera", "photography", "drone", "pet", "pets", "dog", "cat",
            "pet food", "toy", "toys", "collectible", "fishing", "cycling",

            // Gaming & Digital Goods
            "game", "games", "gaming", "steam", "epic games", "playstation", "ps4", "ps5", "xbox",
            "nintendo", "switch", "pubg", "uc", "freefire", "free fire", "diamond", "cod",
            "valorant", "genshin", "roblox", "minecraft", "fortnite", "discord", "nitro",
            "esports", "game topup", "in app", "app purchase", "stickers", "skin",

            // Subscriptions & Streaming
            "subscription", "subscriptions", "streaming", "ott", "netflix", "spotify", "apple music",
            "youtube", "youtube premium", "prime", "amazon prime", "disney", "hbo", "crunchyroll",
            "icloud", "google one", "dropbox", "onedrive", "chatgpt", "openai", "claude", "ai plan",
            "vpn", "patreon", "twitch", "onlyfans", "news app", "premium app",

            // Personal Care, Grooming & Leisure Trips
            "haircut", "salon", "barber", "hair", "beard", "trim", "spa", "massage", "manicure",
            "pedicure", "facial", "grooming", "parlor", "parlour", "tattoo", "piercing",
            "vacation", "holiday", "trip", "tour", "trek", "trekking", "hiking", "hike", "camping",
            "camp", "picnic", "resort", "hotel", "homestay", "airbnb", "flight", "flight ticket",
            "airfare", "movie ticket", "event ticket", "ticket", "souvenir", "outing", "getaway",
            "sightseeing", "boating", "paragliding", "bungee", "rafting",

            // Gifts, Festivals & Misc
            "gift", "gifts", "present", "birthday", "anniversary", "wedding", "bihe", "sagai",
            "bratabandha", "pasni", "shagun", "dakshina", "dashain", "tihar", "holi", "teej",
            "christmas", "new year", "valentine", "flowers", "bouquet", "card", "donation",
            "charity", "daan", "tip", "tips", "bet", "betting", "lottery", "other", "others",
            "misc", "miscellaneous", "general", "extra", "personal", "allowance", "pocket money"
        };

        String[] savings = {
            // Core Savings & Emergency
            "saving", "savings", "bachat", "emergency fund", "emergency", "rainy day", "reserve",
            "buffer", "safety net", "sinking fund", "goal fund", "future fund", "vault", "piggy",
            "piggy bank", "deposit", "bank deposit", "dhukuti", "cooperative", "sahakari",
            "saving account", "savings account", "money box", "khutruke", "backup fund",

            // Investments & Markets
            "invest", "investment", "investments", "lagani", "sip", "systematic investment",
            "mutual fund", "index fund", "etf", "nepse", "share", "shares", "stock", "stocks",
            "equity", "ipo", "fpo", "right share", "broker", "meroshare", "tms", "bond", "bonds",
            "debenture", "treasury", "tbill", "t bill", "capital", "portfolio", "wealth",
            "dividend reinvest", "crypto", "bitcoin", "btc", "eth", "business capital",
            "startup fund", "venture", "side fund",

            // Precious Metals, Property & Long-Term Assets
            "gold", "sun", "silver", "chandi", "bullion", "real estate", "land", "jagga",
            "property downpayment", "downpayment", "down payment", "house fund", "car fund",
            "education fund", "wedding fund", "travel fund", "retirement fund", "asset",

            // Fixed Deposits, Retirement & Life/Endowment Insurance
            "fixed deposit", "fd", "recurring deposit", "rd", "term deposit", "retirement",
            "pension", "cit", "nagarik lagani", "ssf", "social security fund", "epf",
            "karmachari sanchaya", "sanchaya kosh", "pf", "provident fund", "gratuity",
            "life insurance", "endowment", "term insurance", "insurance", "bima", "policy",
            "jeevan bima",

            // Debt Principal Reduction & Extra Payoff
            "debt payoff", "debt repayment", "extra emi", "emi extra", "loan prepayment",
            "prepayment", "loan principal", "principal payment", "loan payoff", "debt free",
            "credit card payoff", "rin tirna", "pay debt"
        };

        Rule[] all = new Rule[needs.length + wants.length + savings.length];
        int idx = 0;
        for (String s : needs) all[idx++] = new Rule(s, Models.BUCKET_NEEDS);
        for (String s : wants) all[idx++] = new Rule(s, Models.BUCKET_WANTS);
        for (String s : savings) all[idx++] = new Rule(s, Models.BUCKET_SAVINGS);

        // Sort longest phrases first so specific rules win over generic words.
        Arrays.sort(all, new Comparator<Rule>() {
            @Override
            public int compare(Rule a, Rule b) {
                return Integer.compare(b.phrase.length(), a.phrase.length());
            }
        });
        return all;
    }
}
