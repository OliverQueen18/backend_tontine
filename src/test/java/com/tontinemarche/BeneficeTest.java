package com.tontinemarche;

import com.tontinemarche.config.CategorieDepenseInitializer;
import com.tontinemarche.domain.entity.*;
import com.tontinemarche.repository.*;
import com.tontinemarche.domain.enums.RoleType;
import com.tontinemarche.security.UserPrincipal;
import com.tontinemarche.service.*;
import com.tontinemarche.domain.enums.TypeMouvement;
import com.tontinemarche.domain.enums.CategorieMouvement;
import com.tontinemarche.dto.DepenseDto;
import com.tontinemarche.exception.ApiException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;

import java.math.BigDecimal;
import java.time.LocalDate;

import static com.tontinemarche.domain.enums.SensOperation.*;
import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(properties = {"spring.sql.init.mode=never", "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect"})
@Import({DashboardService.class, DepenseService.class, CategorieDepenseService.class})
class BeneficeTest {
    @Autowired DashboardService dashboard;
    @Autowired DepenseService service;
    @MockitoBean AgenceService agences;
    @MockitoBean AgentService agents;
    @MockitoBean ClientService clients;
    @MockitoBean CaisseService caisse;
    @MockitoBean AuditService audit;
    @MockitoBean NotificationService notifications;
    @MockitoBean PlatformSettingsService settings;
    @Autowired TestEntityManager em;
    @Autowired DepenseRepository operations;
    @Autowired CategorieDepenseRepository categories;
    @Autowired RestitutionRepository restitutions;

    @Test
    void cycleOperationEtIsolationAgence() {
        LocalDate jour = LocalDate.now();
        Agence a = em.persist(Agence.builder().code("A").nom("A").build());
        Agence b = em.persist(Agence.builder().code("B").nom("B").build());
        em.persist(CategorieDepense.builder().nom("Vente").sens(ENTREE).build());
        when(agences.getEntity(a.getId())).thenReturn(a);
        Utilisateur user = new Utilisateur();
        user.setId(99L);
        user.setAgence(a);
        user.setRole(RoleType.ADMIN_AGENCE);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(new UserPrincipal(user), null));
        try {
            var dto = DepenseDto.builder().agenceId(a.getId()).categorie("Vente").montant(BigDecimal.ONE).build();
            var id = service.create(dto).getId();
            dto.setMontant(BigDecimal.TEN);
            assertThat(service.modifier(id, dto).getMontant()).isEqualByComparingTo("10");
            service.supprimer(id);
            assertThat(service.findAll(null)).isEmpty();
            var autre = em.persist(Depense.builder().agence(b).categorie("Vente").montant(BigDecimal.ONE)
                    .dateDepense(jour).build());
            assertThatThrownBy(() -> service.annuler(autre.getId(), "Erreur")).isInstanceOf(ApiException.class);
            assertThatThrownBy(() -> service.findAll(b.getId())).isInstanceOf(ApiException.class);
            var op = service.create(dto).getId();
            service.valider(op);
            assertThatThrownBy(() -> service.supprimer(op)).isInstanceOf(ApiException.class);
            Caisse journal = em.persist(Caisse.builder().agence(a).dateCaisse(jour).build());
            em.persist(MouvementCaisse.builder().caisse(journal).type(TypeMouvement.ENTREE)
                    .categorie(CategorieMouvement.DEPENSE).reference("OP-" + op)
                    .montant(BigDecimal.TEN).dateHeure(jour.atStartOfDay()).build());
            assertThat(service.annuler(op, "Doublon").getAnnuleeLe()).isNotNull();
            assertThatThrownBy(() -> service.annuler(op, "Doublon")).isInstanceOf(ApiException.class);
            assertThatThrownBy(() -> service.valider(op)).isInstanceOf(ApiException.class);
            verify(caisse).enregistrerMouvement(eq(a.getId()), eq(TypeMouvement.SORTIE),
                    eq(CategorieMouvement.DEPENSE), any(), anyString(), eq("ANN-OP-" + op));
            assertThat(operations.sumImpact(a.getId(), jour, jour, ENTREE)).isZero();
            assertThat(service.findAll(null)).hasSize(1);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void creditsEtRemboursementsComptentDansLeResultatHistorique() {
        LocalDate jour = LocalDate.of(2026, 1, 10);
        Agence a = em.persist(Agence.builder().code("BAM2").nom("Univers des Tontines").build());
        Client client = em.persist(Client.builder().code("C").nomComplet("Client").agence(a).dateAdhesion(jour).build());
        em.persist(Restitution.builder().numeroRecu("R").client(client).agence(a).validee(true)
                .commission(BigDecimal.valueOf(102250)).totalCollecte(BigDecimal.valueOf(1102250))
                .montantNet(BigDecimal.valueOf(1000000)).dateHeure(jour.atStartOfDay()).build());
        for (String nom : new String[]{"Crédit / Prêt", "Remboursement"}) {
            em.persist(CategorieDepense.builder().nom(nom).impactBenefice(false)
                    .necessiteMouvementCaisse(false).build());
        }
        var init = new CategorieDepenseInitializer(categories);
        init.run();
        init.run();
        for (var cat : categories.findAll()) {
            assertThat(cat.getImpactBenefice()).isTrue();
            assertThat(cat.isNecessiteMouvementCaisse()).isTrue();
            assertThat(cat.getSens()).isEqualTo(cat.getNom().equals("Remboursement") ? ENTREE : SORTIE);
        }
        for (int montant : new int[]{-100000, -100000, -100000, 75000, -15383}) {
            String nom = montant > 0 ? "Remboursement" : montant == -15383 ? "Commission Admin" : "Crédit / Prêt";
            em.persist(Depense.builder().agence(a).categorie(nom).sens(montant > 0 ? ENTREE : SORTIE)
                    .montant(BigDecimal.valueOf(Math.abs(montant))).dateDepense(jour).validee(true).build());
        }
        Utilisateur user = new Utilisateur();
        user.setRole(RoleType.SUPER_ADMIN);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(new UserPrincipal(user), null));
        try {
            var resultat = dashboard.getDashboard(a.getId(), null, jour, jour);
            assertThat(resultat.getMontantRevenusPeriode()).isEqualByComparingTo("75000");
            assertThat(resultat.getMontantDepensesPeriode()).isEqualByComparingTo("315383");
            assertThat(resultat.getBeneficeGlobal()).isEqualByComparingTo("-138133");
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void filtreValidationPeriodeAgenceEtImpactSansModifierLesFlux() {
        LocalDate jour = LocalDate.of(2026, 1, 10);
        Agence a = em.persist(Agence.builder().code("A").nom("A").build());
        Agence b = em.persist(Agence.builder().code("B").nom("B").build());
        Client client = em.persist(Client.builder().code("C").nomComplet("Client").agence(a).dateAdhesion(jour).build());
        CategorieDepense apport = em.persist(CategorieDepense.builder().nom("Apport caisse")
                .sens(ENTREE).impactBenefice(null).build());
        new CategorieDepenseInitializer(categories).run();
        for (boolean validee : new boolean[]{true, false}) {
            em.persist(Restitution.builder().numeroRecu("R" + validee).client(client).agence(a)
                    .commission(BigDecimal.TEN).totalCollecte(BigDecimal.TEN).montantNet(BigDecimal.ZERO)
                    .dateHeure(jour.atTime(12, 0)).validee(validee).build());
            em.persist(Depense.builder().agence(a).categorie("Vente").sens(ENTREE)
                    .montant(BigDecimal.ONE).dateDepense(jour).validee(validee).build());
        }
        em.persist(Depense.builder().agence(a).categorie(" apport CAISSE ").sens(ENTREE)
                .montant(BigDecimal.TEN).dateDepense(jour).validee(true).build());
        em.persist(Depense.builder().agence(a).categorie("Salaire").sens(SORTIE)
                .montant(BigDecimal.valueOf(20)).dateDepense(jour).validee(true).build());
        em.persist(Depense.builder().agence(b).categorie("Vente").sens(ENTREE)
                .montant(BigDecimal.TEN).dateDepense(jour).validee(true).build());

        assertThat(operations.sumImpact(a.getId(), jour, jour, ENTREE)).isEqualByComparingTo("1");
        assertThat(operations.sumImpact(null, jour, jour, ENTREE)).isEqualByComparingTo("11");
        assertThat(operations.sumImpact(null, jour, jour, SORTIE)).isEqualByComparingTo("20");
        assertThat(operations.sumImpact(null, jour.plusDays(1), jour.plusDays(1), ENTREE)).isZero();
        assertThat(operations.sumByAgenceBetweenAndSens(a.getId(), jour, jour, ENTREE)).isEqualByComparingTo("11");
        assertThat(restitutions.sumCommissionBetween(jour.atStartOfDay(), jour.atTime(23, 59))).isEqualByComparingTo("10");
        assertThat(restitutions.sumCommissionByAgenceBetween(a.getId(), jour.atStartOfDay(), jour.atTime(23, 59)))
                .isEqualByComparingTo("10");
        Utilisateur user = new Utilisateur();
        user.setRole(RoleType.SUPER_ADMIN);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(new UserPrincipal(user), null));
        try {
            var agence = dashboard.getDashboard(a.getId(), null, jour, jour);
            assertThat(agence.getBeneficeGlobal()).isEqualByComparingTo("-9");
            assertThat(agence.getMontantOperationsEntree()).isEqualByComparingTo("11");
            assertThat(dashboard.getDashboard(null, null, jour, jour).getBeneficeGlobal()).isEqualByComparingTo("1");
        } finally {
            SecurityContextHolder.clearContext();
        }
        apport.setImpactBenefice(true);
        assertThat(operations.sumImpact(a.getId(), jour, jour, ENTREE)).isEqualByComparingTo("11");
    }
}
