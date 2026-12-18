package com.rango.rastreador.usuario;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    @Query("select t from RefreshToken t join fetch t.usuario where t.hash = :hash")
    Optional<RefreshToken> buscarPorHash(@Param("hash") String hash);

    /** So marca se ninguem marcou antes: a data do primeiro uso nunca muda. */
    @Modifying
    @Query("update RefreshToken t set t.usadoEm = :agora where t.id = :id and t.usadoEm is null")
    int marcarUsado(@Param("id") Long id, @Param("agora") Instant agora);

    @Modifying
    @Query("delete from RefreshToken t where t.familia = :familia")
    void apagarFamilia(@Param("familia") String familia);

    @Modifying
    @Query("delete from RefreshToken t where t.expiraEm < :agora")
    void apagarVencidos(@Param("agora") Instant agora);
}
