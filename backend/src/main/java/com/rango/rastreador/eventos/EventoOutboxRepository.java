package com.rango.rastreador.eventos;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface EventoOutboxRepository extends JpaRepository<EventoOutbox, Long> {

    List<EventoOutbox> findTop20ByPublicadoEmIsNullOrderByIdAsc();

    long countByPublicadoEmIsNull();

    boolean existsByPublicadoEmIsNullAndCriadoEmBefore(Instant limite);

    @Transactional
    @Modifying
    @Query("update EventoOutbox e set e.publicadoEm = :quando where e.id = :id")
    void marcarPublicado(@Param("id") Long id, @Param("quando") Instant quando);
}
