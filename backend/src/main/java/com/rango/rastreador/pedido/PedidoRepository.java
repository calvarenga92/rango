package com.rango.rastreador.pedido;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PedidoRepository extends JpaRepository<Pedido, Long> {

    /**
     * So os ids da pagina. Paginar direto a consulta com join fetch dos itens faria o Hibernate trazer
     * TODOS os pedidos e cortar na memoria, porque cada item e uma linha.
     */
    @Query(value = "select p.id from Pedido p where p.status in :status",
            countQuery = "select count(p) from Pedido p where p.status in :status")
    Page<Long> buscarIds(@Param("status") Collection<StatusPedido> status, Pageable pagina);

    @Query("select distinct p from Pedido p left join fetch p.itens where p.id in :ids order by p.criadoEm desc, p.id desc")
    List<Pedido> buscarComItens(@Param("ids") Collection<Long> ids);

    @Query("select p from Pedido p left join fetch p.itens where p.id = :id")
    Optional<Pedido> buscarPorIdComItens(@Param("id") Long id);
}
