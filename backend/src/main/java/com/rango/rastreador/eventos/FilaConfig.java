package com.rango.rastreador.eventos;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.annotation.EnableRabbit;
import org.springframework.amqp.rabbit.config.RetryInterceptorBuilder;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.retry.RejectAndDontRequeueRecoverer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * RabbitMQ so quando {@code app.fila.url} (AMQP_URL) existe, igual ao Redis: sem ela a API sobe igual.
 * Mensagem que falha 3 vezes vai para a fila de falhas (DLQ) em vez de travar as outras ou sumir.
 */
@Configuration
@EnableRabbit
@EnableScheduling
@ConditionalOnExpression("!'${app.fila.url:}'.isBlank()")
public class FilaConfig {

    public static final String EXCHANGE = "pedidos";
    public static final String ROTA_STATUS = "pedido.status";
    public static final String FILA = "pedidos.notificacoes";
    public static final String FILA_FALHAS = "pedidos.notificacoes.falhas";

    @Bean
    CachingConnectionFactory rabbitConnectionFactory(@Value("${app.fila.url}") String url) {
        CachingConnectionFactory conexao = new CachingConnectionFactory(URI.create(url));
        conexao.setConnectionTimeout(3000);
        conexao.setPublisherConfirmType(CachingConnectionFactory.ConfirmType.CORRELATED);
        conexao.setPublisherReturns(true);
        return conexao;
    }

    @Bean
    RabbitAdmin rabbitAdmin(ConnectionFactory conexao) {
        return new RabbitAdmin(conexao);
    }

    @Bean
    RabbitTemplate rabbitTemplate(ConnectionFactory conexao) {
        RabbitTemplate template = new RabbitTemplate(conexao);
        template.setMandatory(true);
        return template;
    }

    @Bean
    TopicExchange pedidosExchange() {
        return new TopicExchange(EXCHANGE);
    }

    @Bean
    Queue filaNotificacoes() {
        return QueueBuilder.durable(FILA).deadLetterExchange("").deadLetterRoutingKey(FILA_FALHAS).build();
    }

    @Bean
    Queue filaFalhas() {
        return QueueBuilder.durable(FILA_FALHAS).build();
    }

    @Bean
    Binding notificacoesNoExchange(Queue filaNotificacoes, TopicExchange pedidosExchange) {
        return BindingBuilder.bind(filaNotificacoes).to(pedidosExchange).with(ROTA_STATUS);
    }

    @Bean
    SimpleRabbitListenerContainerFactory rabbitListenerContainerFactory(ConnectionFactory conexao) {
        SimpleRabbitListenerContainerFactory fabrica = new SimpleRabbitListenerContainerFactory();
        fabrica.setConnectionFactory(conexao);
        fabrica.setPrefetchCount(10);
        fabrica.setMissingQueuesFatal(false);
        fabrica.setAdviceChain(RetryInterceptorBuilder.stateless()
                .maxAttempts(3)
                .backOffOptions(500, 2.0, 3000)
                .recoverer(new RejectAndDontRequeueRecoverer())
                .build());
        return fabrica;
    }

    @Bean
    PublicadorOutbox publicadorOutbox(EventoOutboxRepository repositorio, RabbitTemplate rabbit) {
        return new PublicadorOutbox(repositorio, rabbit);
    }

    @Bean
    ConsumidorNotificacoes consumidorNotificacoes(NotificacaoService notificacoes, ObjectMapper json) {
        return new ConsumidorNotificacoes(notificacoes, json);
    }
}
