-- Lock otimista (@Version): o UPDATE confere a versao lida. Default 0 para os pedidos que ja existem.
ALTER TABLE pedido ADD versao NUMBER(19) DEFAULT 0 NOT NULL;

-- O quadro filtra por status e pagina dos mais novos para os mais antigos.
CREATE INDEX ix_pedido_status_criado ON pedido (status, criado_em DESC, id DESC);
