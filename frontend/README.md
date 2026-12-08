# SRM Credit Engine — Painel do operador

React 19 + Vite + TypeScript (strict). Node 26 (ver `.nvmrc`).

```bash
npm ci
npm run dev     # http://localhost:5173 — /api é encaminhado para o backend em :8080
npm run lint    # oxlint, warning quebra
npm test        # vitest
npm run build   # typecheck + bundle
```

Backend em outra URL: `API_URL=http://host:porta npm run dev`.

## Regras do cliente

- Valores monetários chegam e são exibidos como string decimal; o frontend não faz conta financeira.
- `Idempotency-Key` é gerada por **intenção** de liquidar (ver `src/api/idempotency.ts`), não por
  clique: duplo clique e retry reaproveitam a chave e o recebível já cadastrado.
- Erros da API chegam como RFC 7807 e viram `ApiError` (com `fieldErrors` para validação).
