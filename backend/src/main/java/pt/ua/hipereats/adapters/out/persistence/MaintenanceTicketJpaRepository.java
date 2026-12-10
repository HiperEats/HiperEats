package pt.ua.hipereats.adapters.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

interface MaintenanceTicketJpaRepository extends JpaRepository<MaintenanceTicketEntity, Long> {}
