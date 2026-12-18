-- Schema inicial do Rango no SQLite, igual ao que o ddl-auto do Hibernate criava.
-- "id integer primary key" e o proprio rowid: o SQLite gera o id sozinho.
CREATE TABLE usuario (
    id          integer       PRIMARY KEY,
    nome        varchar(255)  NOT NULL,
    email       varchar(255)  NOT NULL UNIQUE,
    senha_hash  varchar(255)  NOT NULL
);

CREATE TABLE pedido (
    id                integer       PRIMARY KEY,
    cliente           varchar(255)  NOT NULL,
    endereco_entrega  varchar(255)  NOT NULL,
    status            varchar(20)   NOT NULL CHECK (status IN ('RECEBIDO', 'EM_PREPARO', 'SAIU_PARA_ENTREGA', 'ENTREGUE', 'CANCELADO')),
    criado_em         timestamp     NOT NULL,
    atualizado_em     timestamp     NOT NULL
);

CREATE TABLE item_pedido (
    id              integer         PRIMARY KEY,
    descricao       varchar(255)    NOT NULL,
    quantidade      integer         NOT NULL,
    preco_unitario  numeric(10, 2)  NOT NULL,
    pedido_id       bigint          NOT NULL
);
