SET SESSION innodb_lock_wait_timeout = 7200;

-- 交付模块 W03.1：内置角色默认授予项目交付权限位。
-- 权限位只做模块准入；项目角色（负责人/交付成员/验收人）、禁止自验与状态约束由服务层再次校验。
-- sales_staff 含 REVIEW 以支持演示中丙使用内置销售角色担任内部验收人；自定义角色需管理员在角色权限中勾选。
INSERT INTO sys_role_permission (id, role_id, permission_id)
VALUES (UUID_SHORT(), 'org_admin', 'DELIVERY:READ'),
       (UUID_SHORT(), 'org_admin', 'DELIVERY:ADD'),
       (UUID_SHORT(), 'org_admin', 'DELIVERY:UPDATE'),
       (UUID_SHORT(), 'org_admin', 'DELIVERY:SUBMIT'),
       (UUID_SHORT(), 'org_admin', 'DELIVERY:REVIEW'),
       (UUID_SHORT(), 'sales_manager', 'DELIVERY:READ'),
       (UUID_SHORT(), 'sales_manager', 'DELIVERY:ADD'),
       (UUID_SHORT(), 'sales_manager', 'DELIVERY:UPDATE'),
       (UUID_SHORT(), 'sales_manager', 'DELIVERY:SUBMIT'),
       (UUID_SHORT(), 'sales_manager', 'DELIVERY:REVIEW'),
       (UUID_SHORT(), 'sales_staff', 'DELIVERY:READ'),
       (UUID_SHORT(), 'sales_staff', 'DELIVERY:ADD'),
       (UUID_SHORT(), 'sales_staff', 'DELIVERY:UPDATE'),
       (UUID_SHORT(), 'sales_staff', 'DELIVERY:SUBMIT'),
       (UUID_SHORT(), 'sales_staff', 'DELIVERY:REVIEW');

SET SESSION innodb_lock_wait_timeout = DEFAULT;
