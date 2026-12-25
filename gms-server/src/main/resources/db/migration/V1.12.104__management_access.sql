-- 保留游戏账号主键。仅迁移本次升级前已经启用后台访问的账号。
CREATE TABLE bd_admin_role (
  role_key VARCHAR(40) NOT NULL COMMENT '后台岗位编码，root 表示升级前的全权管理员',
  role_name VARCHAR(64) NOT NULL COMMENT '岗位显示名称，由管理员维护',
  revision INT NOT NULL DEFAULT 1 COMMENT '权限编辑版本，从1开始，防止并发覆盖',
  PRIMARY KEY (role_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='管理岗位，独立于游戏职业、GM等级和会员权益';

CREATE TABLE bd_admin_grant (
  role_key VARCHAR(40) NOT NULL COMMENT '关联后台岗位编码',
  permission_key VARCHAR(96) NOT NULL COMMENT '服务端权限白名单中的精确操作编码',
  PRIMARY KEY (role_key, permission_key),
  CONSTRAINT fk_bd_admin_grant_role FOREIGN KEY(role_key) REFERENCES bd_admin_role(role_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='岗位对应的菜单读取和按钮操作权限';

CREATE TABLE bd_admin_assignment (
  account_id INT NOT NULL COMMENT '绑定游戏账号主键，登录还需校验 webadmin 和封禁状态',
  role_key VARCHAR(40) NOT NULL COMMENT '岗位编码，每管理员可同时拥有多个岗位',
  PRIMARY KEY (account_id, role_key),
  CONSTRAINT fk_bd_assignment_role FOREIGN KEY(role_key) REFERENCES bd_admin_role(role_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='管理员账号与岗位多对多关系';

CREATE TABLE bd_admin_audit (
  id BIGINT NOT NULL AUTO_INCREMENT COMMENT '审计流水主键',
  actor VARCHAR(64) NOT NULL COMMENT '经过后台认证的操作人登录名',
  permission_key VARCHAR(96) NOT NULL COMMENT '执行或被拒绝的权限编码',
  operation VARCHAR(190) NOT NULL COMMENT '接口模板或管理操作与对象编号，不含凭证、请求体或查询参数',
  result_code INT NOT NULL COMMENT 'HTTP 状态或业务返回码，20000 表示业务成功',
  occurred_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '数据库记录时间，毫秒精度',
  PRIMARY KEY(id), KEY idx_bd_admin_actor(actor,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='后台操作审计，按主键倒序分页';

INSERT INTO bd_admin_role(role_key,role_name) VALUES
 ('root','系统负责人'),('support','玩家客服'),('editor','内容编辑'),('publisher','发布审核'),
 ('operator','活动运营'),('cashier','收款登记'),('reviewer','财务复核'),('delivery','发货处理'),('auditor','审计查询'),('gm','游戏管理');
INSERT INTO bd_admin_assignment(account_id,role_key) SELECT id,'root' FROM accounts WHERE webadmin=1;
INSERT INTO bd_admin_grant(role_key,permission_key) VALUES
 ('support','game:account:list'),('support','game:character:query'),
 ('editor','game:content:list'),('editor','game:content:edit'),
 ('publisher','game:content:list'),('publisher','game:content:publish'),
 ('operator','game:product:list'),('operator','game:product:edit'),
 ('cashier','game:order:list'),('cashier','game:order:receive'),
 ('reviewer','game:order:list'),('reviewer','game:order:review'),('reviewer','game:order:reconcile'),
 ('delivery','game:order:list'),('delivery','game:order:deliver'),
 ('auditor','system:audit:list'),('auditor','game:order:reconcile'),('auditor','game:order:list'),
 ('gm','game:command:list'),('gm','game:quest:list'),('gm','game:quest:edit');
