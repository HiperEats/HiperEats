export function Brand() {
  return (
    <h1 className="brand">
      <img src="/favicon.svg" alt="" />
      HiperEats
    </h1>
  )
}

export function PageHeader({ title, description, id, illustrated = false }) {
  return (
    <header className={illustrated ? 'page-header illustrated' : 'page-header'}>
      <div>
        <h2 id={id}>{title}</h2>
        {description && <p>{description}</p>}
      </div>
      {illustrated && <img src="/delivery.svg" alt="" />}
    </header>
  )
}

export function TableRegion({ label, children }) {
  return (
    <div className="table-region" tabIndex={0} role="region" aria-label={label}>
      {children}
    </div>
  )
}
