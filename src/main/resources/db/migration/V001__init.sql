-- V001: initial schema and MVP seed.
-- Mirrors specification section 6.3. Migrations are append-only once committed.
-- Business rules that the schema cannot express (single active payment, token
-- uniqueness in a transaction, ledger/cached-status agreement) belong to services.

CREATE TABLE businesses (
  id TEXT PRIMARY KEY,
  name TEXT NOT NULL,
  created_at TEXT NOT NULL
);

CREATE TABLE branches (
  id TEXT PRIMARY KEY,
  business_id TEXT NOT NULL REFERENCES businesses(id),
  name TEXT NOT NULL,
  created_at TEXT NOT NULL
);

CREATE TABLE users (
  id TEXT PRIMARY KEY,
  branch_id TEXT NOT NULL REFERENCES branches(id),
  name TEXT NOT NULL,
  role TEXT NOT NULL CHECK (role IN ('ADMIN','CASHIER','KITCHEN')),
  active INTEGER NOT NULL DEFAULT 1 CHECK (active IN (0,1)),
  created_at TEXT NOT NULL
);

CREATE TABLE categories (
  id TEXT PRIMARY KEY,
  branch_id TEXT NOT NULL REFERENCES branches(id),
  name TEXT NOT NULL,
  sort_order INTEGER NOT NULL DEFAULT 0,
  archived INTEGER NOT NULL DEFAULT 0 CHECK (archived IN (0,1)),
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  UNIQUE (branch_id, name)
);

CREATE TABLE menu_items (
  id TEXT PRIMARY KEY,
  branch_id TEXT NOT NULL REFERENCES branches(id),
  category_id TEXT NOT NULL REFERENCES categories(id),
  name TEXT NOT NULL,
  price_paisa INTEGER NOT NULL CHECK (price_paisa >= 0),
  available INTEGER NOT NULL DEFAULT 1 CHECK (available IN (0,1)),
  archived INTEGER NOT NULL DEFAULT 0 CHECK (archived IN (0,1)),
  sort_order INTEGER NOT NULL DEFAULT 0,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  UNIQUE (branch_id, name)
);

CREATE TABLE daily_tokens (
  branch_id TEXT NOT NULL REFERENCES branches(id),
  business_date TEXT NOT NULL,
  last_seq INTEGER NOT NULL,
  PRIMARY KEY (branch_id, business_date)
);

CREATE TABLE cash_sessions (
  id TEXT PRIMARY KEY,
  branch_id TEXT NOT NULL REFERENCES branches(id),
  business_date TEXT NOT NULL,
  opened_at TEXT NOT NULL,
  opened_by TEXT NOT NULL REFERENCES users(id),
  opening_float_paisa INTEGER NOT NULL CHECK (opening_float_paisa >= 0),
  closed_at TEXT,
  closed_by TEXT REFERENCES users(id),
  expected_cash_paisa INTEGER,
  counted_cash_paisa INTEGER CHECK (counted_cash_paisa IS NULL OR counted_cash_paisa >= 0),
  difference_paisa INTEGER,
  note TEXT
);
CREATE UNIQUE INDEX ux_cash_sessions_one_open
  ON cash_sessions(branch_id) WHERE closed_at IS NULL;

CREATE TABLE orders (
  id TEXT PRIMARY KEY,
  branch_id TEXT NOT NULL REFERENCES branches(id),
  business_date TEXT NOT NULL,
  token_no INTEGER NOT NULL CHECK (token_no > 0),
  order_no TEXT NOT NULL,
  status TEXT NOT NULL CHECK (status IN ('PENDING','PREPARING','READY','COMPLETED','CANCELLED')),
  payment_status TEXT NOT NULL CHECK (payment_status IN ('UNPAID','PAID','REFUNDED')),
  total_paisa INTEGER NOT NULL CHECK (total_paisa >= 0),
  note TEXT,
  cancel_reason TEXT,
  cash_session_id TEXT NOT NULL REFERENCES cash_sessions(id),
  created_by TEXT NOT NULL REFERENCES users(id),
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  ready_at TEXT,
  completed_at TEXT,
  UNIQUE (branch_id, business_date, token_no),
  UNIQUE (branch_id, order_no)
);
CREATE INDEX ix_orders_status ON orders(branch_id, status);
CREATE INDEX ix_orders_date ON orders(branch_id, business_date);
CREATE INDEX ix_orders_created ON orders(created_at);

CREATE TABLE order_items (
  id TEXT PRIMARY KEY,
  order_id TEXT NOT NULL REFERENCES orders(id),
  menu_item_id TEXT REFERENCES menu_items(id),
  item_name TEXT NOT NULL,
  unit_price_paisa INTEGER NOT NULL CHECK (unit_price_paisa >= 0),
  quantity INTEGER NOT NULL CHECK (quantity > 0),
  line_total_paisa INTEGER NOT NULL CHECK (line_total_paisa >= 0)
);
CREATE INDEX ix_order_items_order ON order_items(order_id);
CREATE INDEX ix_order_items_menu ON order_items(menu_item_id);

CREATE TABLE order_status_history (
  id TEXT PRIMARY KEY,
  order_id TEXT NOT NULL REFERENCES orders(id),
  from_status TEXT,
  to_status TEXT NOT NULL,
  reason TEXT,
  changed_by TEXT NOT NULL REFERENCES users(id),
  changed_at TEXT NOT NULL
);
CREATE INDEX ix_osh_order ON order_status_history(order_id);

CREATE TABLE payments (
  id TEXT PRIMARY KEY,
  order_id TEXT NOT NULL REFERENCES orders(id),
  cash_session_id TEXT NOT NULL REFERENCES cash_sessions(id),
  method TEXT NOT NULL CHECK (method IN ('CASH','FONEPAY','ESEWA','KHALTI')),
  amount_paisa INTEGER NOT NULL CHECK (amount_paisa > 0),
  reference TEXT,
  created_by TEXT NOT NULL REFERENCES users(id),
  created_at TEXT NOT NULL
);
CREATE INDEX ix_payments_order ON payments(order_id);
CREATE INDEX ix_payments_session ON payments(cash_session_id);

CREATE TABLE refunds (
  id TEXT PRIMARY KEY,
  payment_id TEXT NOT NULL REFERENCES payments(id),
  order_id TEXT NOT NULL REFERENCES orders(id),
  cash_session_id TEXT NOT NULL REFERENCES cash_sessions(id),
  method TEXT NOT NULL CHECK (method IN ('CASH','FONEPAY','ESEWA','KHALTI')),
  amount_paisa INTEGER NOT NULL CHECK (amount_paisa > 0),
  reason TEXT NOT NULL,
  created_by TEXT NOT NULL REFERENCES users(id),
  created_at TEXT NOT NULL
);
CREATE INDEX ix_refunds_order ON refunds(order_id);
CREATE INDEX ix_refunds_session ON refunds(cash_session_id);

CREATE TABLE print_jobs (
  id TEXT PRIMARY KEY,
  order_id TEXT NOT NULL REFERENCES orders(id),
  kind TEXT NOT NULL CHECK (kind IN ('TOKEN','RECEIPT','REPRINT')),
  status TEXT NOT NULL CHECK (status IN ('PENDING','PRINTING','DONE','FAILED')),
  attempts INTEGER NOT NULL DEFAULT 0,
  last_error TEXT,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL
);
CREATE INDEX ix_print_jobs_status ON print_jobs(status);

CREATE TABLE audit_logs (
  id TEXT PRIMARY KEY,
  branch_id TEXT NOT NULL REFERENCES branches(id),
  entity_type TEXT NOT NULL,
  entity_id TEXT NOT NULL,
  action TEXT NOT NULL,
  details TEXT,
  actor_id TEXT NOT NULL REFERENCES users(id),
  created_at TEXT NOT NULL
);
CREATE INDEX ix_audit_entity ON audit_logs(entity_type, entity_id);
CREATE INDEX ix_audit_created ON audit_logs(created_at);

CREATE TABLE settings (
  branch_id TEXT NOT NULL REFERENCES branches(id),
  key TEXT NOT NULL,
  value TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  PRIMARY KEY (branch_id, key)
);

-- Seed: one business, one branch and the default ADMIN actor. Not a login system.
INSERT INTO businesses (id, name, created_at)
VALUES ('019a0000-0000-7000-8000-000000000001', 'Tiffinly', '2026-01-01T00:00:00+05:45');

INSERT INTO branches (id, business_id, name, created_at)
VALUES ('019a0000-0000-7000-8000-000000000002',
        '019a0000-0000-7000-8000-000000000001',
        'Main Canteen',
        '2026-01-01T00:00:00+05:45');

INSERT INTO users (id, branch_id, name, role, active, created_at)
VALUES ('019a0000-0000-7000-8000-000000000003',
        '019a0000-0000-7000-8000-000000000002',
        'Canteen Operator',
        'ADMIN',
        1,
        '2026-01-01T00:00:00+05:45');
