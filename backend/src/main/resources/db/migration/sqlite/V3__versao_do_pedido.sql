-- Lock otimista (@Version): o UPDATE confere a versao lida. Default 0 para os pedidos que ja existem.
ALTER TABLE pedido ADD COLUMN versao bigint DEFAULT 0 NOT NULL;
