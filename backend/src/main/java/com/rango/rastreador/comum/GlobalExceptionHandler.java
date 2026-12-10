package com.rango.rastreador.comum;

import com.rango.rastreador.pedido.ChaveIdempotenciaInvalidaException;
import com.rango.rastreador.pedido.ChaveIdempotenciaReutilizadaException;
import com.rango.rastreador.pedido.PedidoNaoEncontradoException;
import com.rango.rastreador.pedido.PedidoReservadoException;
import com.rango.rastreador.pedido.RequisicaoEmAndamentoException;
import com.rango.rastreador.redis.RedisIndisponivelException;
import com.rango.rastreador.pedido.TransicaoInvalidaException;
import com.rango.rastreador.usuario.CredenciaisInvalidasException;
import com.rango.rastreador.usuario.EmailJaCadastradoException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> dadosInvalidos(MethodArgumentNotValidException ex) {
        List<String> detalhes = ex.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getDefaultMessage)
                .toList();

        return ResponseEntity.badRequest()
                .body(ApiError.de("DADOS_INVALIDOS", "Verifique os campos informados", detalhes));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> corpoIlegivel(HttpMessageNotReadableException ex) {
        return ResponseEntity.badRequest()
                .body(ApiError.de("DADOS_INVALIDOS", "Corpo da requisição inválido ou com valor desconhecido"));
    }

    @ExceptionHandler(PedidoNaoEncontradoException.class)
    public ResponseEntity<ApiError> pedidoNaoEncontrado(PedidoNaoEncontradoException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiError.de("PEDIDO_NAO_ENCONTRADO", ex.getMessage()));
    }

    @ExceptionHandler(TransicaoInvalidaException.class)
    public ResponseEntity<ApiError> transicaoInvalida(TransicaoInvalidaException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiError.de("TRANSICAO_INVALIDA", ex.getMessage()));
    }

    @ExceptionHandler(ChaveIdempotenciaInvalidaException.class)
    public ResponseEntity<ApiError> chaveIdempotenciaInvalida(ChaveIdempotenciaInvalidaException ex) {
        return ResponseEntity.badRequest()
                .body(ApiError.de("DADOS_INVALIDOS", "Verifique os campos informados", java.util.List.of(ex.getMessage())));
    }

    @ExceptionHandler(ChaveIdempotenciaReutilizadaException.class)
    public ResponseEntity<ApiError> chaveIdempotenciaReutilizada(ChaveIdempotenciaReutilizadaException ex) {
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(ApiError.de("CHAVE_IDEMPOTENCIA_REUTILIZADA", ex.getMessage()));
    }

    @ExceptionHandler(RequisicaoEmAndamentoException.class)
    public ResponseEntity<ApiError> requisicaoEmAndamento(RequisicaoEmAndamentoException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiError.de("REQUISICAO_EM_ANDAMENTO", ex.getMessage()));
    }

    @ExceptionHandler(PedidoReservadoException.class)
    public ResponseEntity<ApiError> pedidoReservado(PedidoReservadoException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiError.de("PEDIDO_RESERVADO", ex.getMessage()));
    }

    @ExceptionHandler(RedisIndisponivelException.class)
    public ResponseEntity<ApiError> servicoIndisponivel(RedisIndisponivelException ex) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ApiError.de("SERVICO_INDISPONIVEL", ex.getMessage()));
    }

    @ExceptionHandler(EmailJaCadastradoException.class)
    public ResponseEntity<ApiError> emailJaCadastrado(EmailJaCadastradoException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiError.de("EMAIL_JA_CADASTRADO", ex.getMessage()));
    }

    @ExceptionHandler(CredenciaisInvalidasException.class)
    public ResponseEntity<ApiError> credenciaisInvalidas(CredenciaisInvalidasException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ApiError.de("CREDENCIAIS_INVALIDAS", ex.getMessage()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> erroInesperado(Exception ex) {
        log.error("Erro nao tratado", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiError.de("ERRO_INTERNO", "Ocorreu um erro inesperado"));
    }
}
