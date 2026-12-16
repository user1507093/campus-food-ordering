-- 在服务器上执行（也可以直接在宝塔「数据库」页面创建）
-- 把下面的密码换成你自己的强密码，并与 campus-order.service 中 DB_PASSWORD 保持一致
CREATE DATABASE IF NOT EXISTS campus_order
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_general_ci;

CREATE USER IF NOT EXISTS 'campus'@'127.0.0.1' IDENTIFIED BY '改成你的数据库密码';
ALTER USER 'campus'@'127.0.0.1' IDENTIFIED BY '改成你的数据库密码';
GRANT ALL PRIVILEGES ON campus_order.* TO 'campus'@'127.0.0.1';
FLUSH PRIVILEGES;

-- 说明：不需要手动建表或导入本地数据。
-- 后端首次启动会自动建表，并写入 29 道菜、演示账号、地址和优惠券。
