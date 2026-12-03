/** A page of another role (HE-184). The backend refuses its API calls too (403). */
export default function ForbiddenPage() {
  return (
    <section data-testid="forbidden">
      <h2>Forbidden</h2>
      <p>Your role cannot open this page.</p>
    </section>
  )
}
