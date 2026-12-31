-- Optional single-user Cloudflare D1 schema for Khata BYO-Cloudflare sync.
-- The app creates these tables automatically when you tap "Test & Save" in Settings -> Cloud & Backup.
-- Included here as reference only.

CREATE TABLE IF NOT EXISTS categories (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    type TEXT NOT NULL CHECK (type IN ('expense', 'income')),
    bucket TEXT NOT NULL DEFAULT 'wants' CHECK (bucket IN ('needs', 'wants', 'savings')),
    icon TEXT NOT NULL DEFAULT 'tag',
    sort_order INTEGER NOT NULL DEFAULT 0,
    updated_at_ms INTEGER NOT NULL,
    deleted_at_ms INTEGER
);

CREATE TABLE IF NOT EXISTS entries (
    id TEXT PRIMARY KEY,
    type TEXT NOT NULL CHECK (type IN ('expense', 'income')),
    amount_paisa INTEGER NOT NULL CHECK (amount_paisa >= 0),
    charge_paisa INTEGER NOT NULL DEFAULT 0 CHECK (charge_paisa >= 0),
    category_id TEXT NOT NULL,
    date_ms INTEGER NOT NULL,
    month_key TEXT NOT NULL,
    remarks TEXT NOT NULL DEFAULT '',
    source TEXT NOT NULL DEFAULT 'manual' CHECK (source IN ('manual', 'pdf')),
    provider TEXT NOT NULL DEFAULT 'cash',
    ref_no TEXT,
    updated_at_ms INTEGER NOT NULL,
    deleted_at_ms INTEGER
);

CREATE TABLE IF NOT EXISTS loans (
    id TEXT PRIMARY KEY,
    direction TEXT NOT NULL CHECK (direction IN ('lent', 'borrowed')),
    person TEXT NOT NULL,
    amount_paisa INTEGER NOT NULL CHECK (amount_paisa > 0),
    date_ms INTEGER NOT NULL,
    note TEXT NOT NULL DEFAULT '',
    settled_at_ms INTEGER,
    updated_at_ms INTEGER NOT NULL,
    deleted_at_ms INTEGER
);

CREATE TABLE IF NOT EXISTS user_budgets (
    id INTEGER PRIMARY KEY CHECK (id = 1),
    monthly_paisa INTEGER NOT NULL DEFAULT 0 CHECK (monthly_paisa >= 0),
    splits_json TEXT NOT NULL DEFAULT '{}',
    updated_at_ms INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_categories_updated ON categories(updated_at_ms);
CREATE INDEX IF NOT EXISTS idx_entries_updated ON entries(updated_at_ms);
CREATE INDEX IF NOT EXISTS idx_entries_month ON entries(month_key);
CREATE INDEX IF NOT EXISTS idx_loans_updated ON loans(updated_at_ms);
