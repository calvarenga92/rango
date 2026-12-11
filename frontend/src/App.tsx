import { useEffect, useState } from 'react';
import { LoginPage } from './auth/LoginPage';
import { useAuth } from './auth/contexto';
import { Rodape } from './componentes/Rodape';
import { PedidosPage } from './pedidos/PedidosPage';
import { RedisAoVivoPage } from './redis/RedisAoVivoPage';

// Sem roteador: a única outra tela é a "Redis ao vivo", aberta por #redis (dá para mandar o link).
function useTelaPeloHash() {
  const [hash, setHash] = useState(() => window.location.hash);
  useEffect(() => {
    const aoMudar = () => setHash(window.location.hash);
    window.addEventListener('hashchange', aoMudar);
    return () => window.removeEventListener('hashchange', aoMudar);
  }, []);
  return hash === '#redis' ? 'redis' : 'pedidos';
}

export function App() {
  const { autenticado } = useAuth();
  const tela = useTelaPeloHash();
  return (
    <div className="app">
      {!autenticado ? <LoginPage /> : tela === 'redis' ? <RedisAoVivoPage /> : <PedidosPage />}
      <Rodape />
    </div>
  );
}
