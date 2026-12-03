import { Component, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { finalize } from 'rxjs';
import { mensagemDoErro } from '../core/mensagens';
import { CONTA_DEMO, SessaoService } from '../core/sessao.service';

@Component({
  selector: 'app-login',
  imports: [ReactiveFormsModule],
  templateUrl: './login.component.html',
})
export class LoginComponent {
  private readonly sessao = inject(SessaoService);
  private readonly router = inject(Router);

  readonly modo = signal<'entrar' | 'cadastrar'>('entrar');
  readonly enviando = signal(false);
  readonly erro = signal<string | null>(
    inject(ActivatedRoute).snapshot.queryParamMap.get('motivo') === 'expirou'
      ? 'Sua sessão expirou. Entre novamente.'
      : null,
  );
  readonly demo = CONTA_DEMO;

  readonly form = inject(NonNullableFormBuilder).group({
    email: ['', Validators.required],
    senha: ['', [Validators.required, Validators.minLength(6)]],
  });

  alternarModo(): void {
    this.modo.update((m) => (m === 'entrar' ? 'cadastrar' : 'entrar'));
    this.erro.set(null);
  }

  usarDemo(): void {
    this.modo.set('entrar');
    this.form.setValue({ email: CONTA_DEMO.email, senha: CONTA_DEMO.senha });
    this.enviar();
  }

  enviar(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.enviando.set(true);
    this.erro.set(null);
    const credenciais = this.form.getRawValue();
    const chamada = this.modo() === 'entrar' ? this.sessao.entrar(credenciais) : this.sessao.cadastrar(credenciais);
    chamada.pipe(finalize(() => this.enviando.set(false))).subscribe({
      next: () => this.router.navigate(['/pedidos']),
      error: (e) => this.erro.set(mensagemDoErro(e)),
    });
  }
}
