-- Outbox: o evento entra na mesma transacao do pedido e e publicado na fila depois.
CREATE TABLE evento_outbox (
    id            integer        PRIMARY KEY,
    evento_id     varchar(36)    NOT NULL UNIQUE,
    conteudo      varchar(1000)  NOT NULL,
    criado_em     timestamp      NOT NULL,
    publicado_em  timestamp
);

-- Avisos criados pelo consumidor. A chave unica impede dois avisos para o mesmo evento.
CREATE TABLE notificacao (
    id         integer       PRIMARY KEY,
    evento_id  varchar(36)   NOT NULL UNIQUE,
    pedido_id  bigint        NOT NULL,
    mensagem   varchar(255)  NOT NULL,
    criada_em  timestamp     NOT NULL
);
