-- O ddl-auto nunca criou estes indices: ate aqui, listar e juntar os itens varria a tabela inteira.
-- Ficam numa versao propria para chegar tambem aos bancos que ja existiam.
CREATE INDEX ix_pedido_status_criado ON pedido (status, criado_em DESC, id DESC);
CREATE INDEX ix_item_pedido_pedido ON item_pedido (pedido_id);
CREATE INDEX ix_notificacao_pedido ON notificacao (pedido_id);
