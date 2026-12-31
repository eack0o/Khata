package com.khata.expensetracker.data;

public final class Models {
    public static final String TYPE_EXPENSE = "expense";
    public static final String TYPE_INCOME = "income";

    public static final String SOURCE_MANUAL = "manual";
    public static final String SOURCE_PDF = "pdf";

    public static final String SYNC_PENDING = "pending";
    public static final String SYNC_SYNCED = "synced";

    public static final String BUCKET_NEEDS = "needs";
    public static final String BUCKET_WANTS = "wants";
    public static final String BUCKET_SAVINGS = "savings";

    public static final String DIRECTION_LENT = "lent";
    public static final String DIRECTION_BORROWED = "borrowed";

    private Models() {}

    public static final class Category {
        public String id;
        public String name;
        public String type;
        public String bucket; // "needs", "wants", or "savings" (expense categories)
        public String icon;   // CategoryIcons key (e.g. "food", "plane", "tag")
        public int sortOrder;
        public long updatedAtMs;
        public Long deletedAtMs;
        public String syncState;
    }

    public static final class Entry {
        public String id;
        public String type;
        public long amountPaisa;
        public long chargePaisa;
        public String categoryId;
        public String categoryName;
        public String categoryIcon;
        public long dateMs;
        public String monthKey;
        public String remarks;
        public String source;
        public String provider; // e.g. "cash", "esewa", "khalti", "nabil", "bank"
        public String refNo;
        public long updatedAtMs;
        public Long deletedAtMs;
        public String syncState;
    }

    public static final class MonthSummary {
        public long incomePaisa;
        public long expensePaisa;

        public long balancePaisa() {
            return incomePaisa - expensePaisa;
        }
    }

    public static final class CategoryTotal {
        public String categoryId;
        public String categoryName;
        public long totalPaisa;
    }

    public static final class MonthTotal {
        public String monthKey;
        public long incomePaisa;
        public long expensePaisa;
    }

    public static final class ChartBar {
        public String label;
        public long incomePaisa;
        public long expensePaisa;
        public boolean highlighted;

        public ChartBar(String label, boolean highlighted) {
            this.label = label;
            this.highlighted = highlighted;
        }
    }

    public static final class Loan {
        public String id;
        public String direction; // "lent" or "borrowed"
        public String person;
        public long amountPaisa;
        public long dateMs;
        public String note;
        public Long settledAtMs;
        public long updatedAtMs;
        public Long deletedAtMs;
        public String syncState;
    }
}
