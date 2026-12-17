import { ShieldAlert } from 'lucide-react'
import { PageHeader } from '../components/UI'

/** A page of another role (HE-184). The backend refuses its API calls too (403). */
export default function ForbiddenPage() {
  return (
    <section className="panel" data-testid="forbidden">
      <ShieldAlert aria-hidden="true" />
      <PageHeader title="Forbidden" description="Your role cannot open this page." />
    </section>
  )
}
