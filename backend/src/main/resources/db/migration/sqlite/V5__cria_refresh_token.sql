-- Uma linha por refresh token emitido. Guarda so o hash: quem ler o banco nao consegue usar o token.
-- familia = todos os tokens que nasceram do mesmo login; e apagada inteira ao sair ou em caso de reuso.
CREATE TABLE refresh_token (
    id          integer      PRIMARY KEY,
    usuario_id  bigint       NOT NULL REFERENCES usuario (id),
    familia     varchar(36)  NOT NULL,
    hash        varchar(64)  NOT NULL UNIQUE,
    expira_em   timestamp    NOT NULL,
    usado_em    timestamp
);

CREATE INDEX ix_refresh_token_familia ON refresh_token (familia);
CREATE INDEX ix_refresh_token_expira ON refresh_token (expira_em);
