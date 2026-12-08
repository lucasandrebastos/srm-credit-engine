import { useState } from 'react'
import { OperatorPanel } from './operator/OperatorPanel'
import { StatementGrid } from './statement/StatementGrid'

export default function App() {
  // Incrementado a cada liquidação: o extrato rebusca e mostra a nova linha sem recarregar a página.
  const [statementVersion, setStatementVersion] = useState(0)

  return (
    <main>
      <h1>SRM Credit Engine — Painel do operador</h1>
      <OperatorPanel onSettled={() => setStatementVersion((version) => version + 1)} />
      <StatementGrid refreshKey={statementVersion} />
    </main>
  )
}
