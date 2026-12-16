package com.rango.rastreador.eventos;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificacaoRepository extends JpaRepository<Notificacao, Long> {

    boolean existsByEventoId(String eventoId);

    List<Notificacao> findByPedidoIdOrderByIdAsc(Long pedidoId);
}
