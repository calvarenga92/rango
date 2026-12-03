import { CurrencyPipe } from '@angular/common';
import { Component, computed, inject, output, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { finalize } from 'rxjs';
import { mensagemDoErro } from '../core/mensagens';
import { PedidosService } from '../core/pedidos.service';
import { Pedido } from '../core/tipos';

@Component({
  selector: 'app-novo-pedido',
  imports: [ReactiveFormsModule, CurrencyPipe],
  templateUrl: './novo-pedido.component.html',
})
export class NovoPedidoComponent {
  private readonly fb = inject(NonNullableFormBuilder);
  private readonly pedidos = inject(PedidosService);

  readonly criado = output<Pedido>();
  readonly fechar = output<void>();

  readonly enviando = signal(false);
  readonly erro = signal<string | null>(null);

  readonly form = this.fb.group({
    cliente: ['', Validators.required],
    enderecoEntrega: ['', Validators.required],
    itens: this.fb.array([this.novoItem()]),
  });

  private readonly valores = toSignal(this.form.valueChanges, { initialValue: this.form.getRawValue() });

  /** Prévia do total; o valor que vale é o que o backend calcula e devolve. */
  readonly total = computed(() =>
    (this.valores().itens ?? []).reduce((soma, i) => soma + (i.quantidade ?? 0) * (i.precoUnitario ?? 0), 0),
  );

  get itens() {
    return this.form.controls.itens;
  }

  adicionarItem(): void {
    this.itens.push(this.novoItem());
  }

  removerItem(indice: number): void {
    if (this.itens.length > 1) this.itens.removeAt(indice);
  }

  enviar(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.enviando.set(true);
    this.erro.set(null);
    this.pedidos
      .criar(this.form.getRawValue())
      .pipe(finalize(() => this.enviando.set(false)))
      .subscribe({
        next: (pedido) => this.criado.emit(pedido),
        error: (e) => this.erro.set(mensagemDoErro(e)),
      });
  }

  private novoItem() {
    return this.fb.group({
      descricao: ['', Validators.required],
      quantidade: [1, [Validators.required, Validators.min(1)]],
      precoUnitario: [0, [Validators.required, Validators.min(0.01)]],
    });
  }
}
