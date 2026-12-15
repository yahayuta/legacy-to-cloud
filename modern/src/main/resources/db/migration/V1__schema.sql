-- Started from migration/converted/schema.sql (the converter's output) and reviewed by hand.
-- Decisions taken in review:
--   * status stays CHAR(1): the values never have padding, and the CHECK keeps them to one letter.
--   * order_date is TIMESTAMP(0), because Oracle DATE carries a time; LOCALTIMESTAMP(0) replaces SYSDATE.
--   * Oracle turned '' into NULL. The application keeps that meaning (OrderService), so the data
--     reconciles 1:1 and "no note" has one representation.

CREATE TABLE customers (
  customer_code  VARCHAR(10)  NOT NULL,
  customer_name  VARCHAR(100) NOT NULL,
  prefecture     VARCHAR(10),
  CONSTRAINT pk_customers PRIMARY KEY (customer_code)
);

CREATE TABLE products (
  product_code  VARCHAR(20)  NOT NULL,
  product_name  VARCHAR(100) NOT NULL,
  unit_price    INTEGER      NOT NULL,
  CONSTRAINT pk_products PRIMARY KEY (product_code)
);

CREATE TABLE orders (
  order_no       BIGINT       NOT NULL,
  customer_code  VARCHAR(10)  NOT NULL,
  order_date     TIMESTAMP(0) DEFAULT LOCALTIMESTAMP(0) NOT NULL,
  status         CHAR(1)      DEFAULT 'N' NOT NULL,
  note           VARCHAR(200),
  total_amount   BIGINT       NOT NULL,
  CONSTRAINT pk_orders PRIMARY KEY (order_no),
  CONSTRAINT fk_orders_customer FOREIGN KEY (customer_code) REFERENCES customers (customer_code),
  CONSTRAINT ck_orders_status CHECK (status IN ('N', 'S', 'C'))
);

CREATE TABLE order_lines (
  order_no      BIGINT      NOT NULL,
  line_no       SMALLINT    NOT NULL,
  product_code  VARCHAR(20) NOT NULL,
  quantity      INTEGER     NOT NULL,
  unit_price    INTEGER     NOT NULL,
  CONSTRAINT pk_order_lines PRIMARY KEY (order_no, line_no),
  CONSTRAINT fk_lines_order FOREIGN KEY (order_no) REFERENCES orders (order_no),
  CONSTRAINT fk_lines_product FOREIGN KEY (product_code) REFERENCES products (product_code)
);

CREATE SEQUENCE order_no_seq START WITH 100001 INCREMENT BY 1;
