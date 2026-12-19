CREATE TABLE users (
    id            BIGSERIAL PRIMARY KEY,
    email         VARCHAR(254) NOT NULL UNIQUE,
    full_name     VARCHAR(120) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    role          VARCHAR(16)  NOT NULL CHECK (role IN ('ADMIN', 'MANAGER', 'STAFF')),
    enabled       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE refresh_tokens (
    id          BIGSERIAL PRIMARY KEY,
    user_id     BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash  VARCHAR(64) NOT NULL UNIQUE,
    family_id   UUID        NOT NULL,
    expires_at  TIMESTAMPTZ NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    revoked_at  TIMESTAMPTZ
);
CREATE INDEX refresh_tokens_family_idx ON refresh_tokens (family_id);

CREATE TABLE categories (
    id          BIGSERIAL PRIMARY KEY,
    name        VARCHAR(80)  NOT NULL UNIQUE,
    description VARCHAR(255)
);

CREATE TABLE suppliers (
    id           BIGSERIAL PRIMARY KEY,
    name         VARCHAR(120) NOT NULL UNIQUE,
    contact_name VARCHAR(120),
    email        VARCHAR(254),
    phone        VARCHAR(20),
    city         VARCHAR(80),
    gstin        VARCHAR(15)
);

CREATE TABLE warehouses (
    id   BIGSERIAL PRIMARY KEY,
    code VARCHAR(16)  NOT NULL UNIQUE,
    name VARCHAR(120) NOT NULL,
    city VARCHAR(80)
);

CREATE TABLE products (
    id            BIGSERIAL PRIMARY KEY,
    sku           VARCHAR(40)    NOT NULL UNIQUE,
    name          VARCHAR(160)   NOT NULL,
    description   VARCHAR(1000),
    category_id   BIGINT REFERENCES categories (id),
    supplier_id   BIGINT REFERENCES suppliers (id),
    unit          VARCHAR(12)    NOT NULL CHECK (unit IN ('PCS', 'KG', 'METRE', 'SHEET', 'LENGTH', 'BOX', 'LITRE', 'SET')),
    unit_cost     NUMERIC(12, 2) NOT NULL CHECK (unit_cost >= 0),
    selling_price NUMERIC(12, 2) NOT NULL CHECK (selling_price >= 0),
    reorder_level NUMERIC(14, 3) NOT NULL DEFAULT 0 CHECK (reorder_level >= 0),
    active        BOOLEAN        NOT NULL DEFAULT TRUE,
    version       BIGINT         NOT NULL DEFAULT 0,
    created_at    TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ    NOT NULL DEFAULT now()
);
CREATE INDEX products_category_idx ON products (category_id);
CREATE INDEX products_name_idx ON products (lower(name));

-- Current stock per product and warehouse. Written only together with a ledger row, inside the same transaction.
CREATE TABLE stock_levels (
    product_id   BIGINT         NOT NULL REFERENCES products (id),
    warehouse_id BIGINT         NOT NULL REFERENCES warehouses (id),
    quantity     NUMERIC(14, 3) NOT NULL DEFAULT 0 CHECK (quantity >= 0),
    reserved     NUMERIC(14, 3) NOT NULL DEFAULT 0 CHECK (reserved >= 0),
    updated_at   TIMESTAMPTZ    NOT NULL DEFAULT now(),
    PRIMARY KEY (product_id, warehouse_id),
    CHECK (reserved <= quantity)
);
CREATE INDEX stock_levels_warehouse_idx ON stock_levels (warehouse_id);

-- Every movement has a positive quantity; from_warehouse is where stock leaves, to_warehouse where it arrives.
CREATE TABLE stock_movements (
    id                BIGSERIAL PRIMARY KEY,
    type              VARCHAR(12)    NOT NULL CHECK (type IN ('IN', 'OUT', 'TRANSFER', 'ADJUSTMENT')),
    product_id        BIGINT         NOT NULL REFERENCES products (id),
    from_warehouse_id BIGINT REFERENCES warehouses (id),
    to_warehouse_id   BIGINT REFERENCES warehouses (id),
    quantity          NUMERIC(14, 3) NOT NULL CHECK (quantity > 0),
    unit_cost         NUMERIC(12, 2),
    reference         VARCHAR(40),
    note              VARCHAR(255),
    created_by        BIGINT REFERENCES users (id),
    created_at        TIMESTAMPTZ    NOT NULL DEFAULT now(),
    CHECK (
        (type = 'IN' AND from_warehouse_id IS NULL AND to_warehouse_id IS NOT NULL) OR
        (type = 'OUT' AND from_warehouse_id IS NOT NULL AND to_warehouse_id IS NULL) OR
        (type = 'TRANSFER' AND from_warehouse_id IS NOT NULL AND to_warehouse_id IS NOT NULL
            AND from_warehouse_id <> to_warehouse_id) OR
        (type = 'ADJUSTMENT' AND (from_warehouse_id IS NULL) <> (to_warehouse_id IS NULL))
    )
);
CREATE INDEX stock_movements_product_idx ON stock_movements (product_id, created_at DESC);
CREATE INDEX stock_movements_created_idx ON stock_movements (created_at);

CREATE FUNCTION stock_movements_immutable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'stock_movements is an append-only ledger: % is not allowed', TG_OP
        USING ERRCODE = 'restrict_violation';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER stock_movements_no_update_delete
    BEFORE UPDATE OR DELETE ON stock_movements
    FOR EACH ROW EXECUTE FUNCTION stock_movements_immutable();

CREATE TRIGGER stock_movements_no_truncate
    BEFORE TRUNCATE ON stock_movements
    FOR EACH STATEMENT EXECUTE FUNCTION stock_movements_immutable();

CREATE SEQUENCE purchase_order_number_seq;
CREATE TABLE purchase_orders (
    id            BIGSERIAL PRIMARY KEY,
    number        VARCHAR(20) NOT NULL UNIQUE,
    supplier_id   BIGINT      NOT NULL REFERENCES suppliers (id),
    warehouse_id  BIGINT      NOT NULL REFERENCES warehouses (id),
    status        VARCHAR(12) NOT NULL CHECK (status IN ('DRAFT', 'ORDERED', 'RECEIVED', 'CANCELLED')),
    expected_date DATE,
    notes         VARCHAR(500),
    created_by    BIGINT REFERENCES users (id),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    ordered_at    TIMESTAMPTZ,
    received_at   TIMESTAMPTZ,
    cancelled_at  TIMESTAMPTZ,
    version       BIGINT      NOT NULL DEFAULT 0
);
CREATE INDEX purchase_orders_status_idx ON purchase_orders (status, created_at DESC);

CREATE TABLE purchase_order_lines (
    id                BIGSERIAL PRIMARY KEY,
    purchase_order_id BIGINT         NOT NULL REFERENCES purchase_orders (id) ON DELETE CASCADE,
    product_id        BIGINT         NOT NULL REFERENCES products (id),
    quantity          NUMERIC(14, 3) NOT NULL CHECK (quantity > 0),
    unit_cost         NUMERIC(12, 2) NOT NULL CHECK (unit_cost >= 0),
    UNIQUE (purchase_order_id, product_id)
);

CREATE SEQUENCE sales_order_number_seq;
CREATE TABLE sales_orders (
    id            BIGSERIAL PRIMARY KEY,
    number        VARCHAR(20)  NOT NULL UNIQUE,
    customer_name VARCHAR(120) NOT NULL,
    warehouse_id  BIGINT       NOT NULL REFERENCES warehouses (id),
    status        VARCHAR(12)  NOT NULL CHECK (status IN ('DRAFT', 'RESERVED', 'SHIPPED', 'CANCELLED')),
    notes         VARCHAR(500),
    created_by    BIGINT REFERENCES users (id),
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    reserved_at   TIMESTAMPTZ,
    shipped_at    TIMESTAMPTZ,
    cancelled_at  TIMESTAMPTZ,
    version       BIGINT       NOT NULL DEFAULT 0
);
CREATE INDEX sales_orders_status_idx ON sales_orders (status, created_at DESC);

CREATE TABLE sales_order_lines (
    id             BIGSERIAL PRIMARY KEY,
    sales_order_id BIGINT         NOT NULL REFERENCES sales_orders (id) ON DELETE CASCADE,
    product_id     BIGINT         NOT NULL REFERENCES products (id),
    quantity       NUMERIC(14, 3) NOT NULL CHECK (quantity > 0),
    unit_price     NUMERIC(12, 2) NOT NULL CHECK (unit_price >= 0),
    UNIQUE (sales_order_id, product_id)
);

CREATE TABLE notifications (
    id           BIGSERIAL PRIMARY KEY,
    type         VARCHAR(20)  NOT NULL CHECK (type IN ('LOW_STOCK')),
    product_id   BIGINT REFERENCES products (id),
    message      VARCHAR(255) NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    closed_at    TIMESTAMPTZ,
    closed_by    BIGINT REFERENCES users (id),
    close_reason VARCHAR(16) CHECK (close_reason IN ('ACKNOWLEDGED', 'RESTOCKED')),
    CHECK ((closed_at IS NULL) = (close_reason IS NULL))
);
-- At most one open alert of a type per product, so the scheduled job can run as often as it likes.
CREATE UNIQUE INDEX notifications_open_uq ON notifications (product_id, type) WHERE closed_at IS NULL;
CREATE INDEX notifications_created_idx ON notifications (created_at DESC);

CREATE TABLE audit_log (
    id          BIGSERIAL PRIMARY KEY,
    actor_id    BIGINT REFERENCES users (id),
    actor_email VARCHAR(254),
    action      VARCHAR(40)  NOT NULL,
    entity_type VARCHAR(30)  NOT NULL,
    entity_id   BIGINT,
    details     VARCHAR(500),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX audit_log_created_idx ON audit_log (created_at DESC);
