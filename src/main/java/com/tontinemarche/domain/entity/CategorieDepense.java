package com.tontinemarche.domain.entity;

import com.tontinemarche.domain.enums.StatutEntity;
import com.tontinemarche.domain.enums.SensOperation;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "categories_depenses", uniqueConstraints = {
        @UniqueConstraint(columnNames = {"nom"})
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CategorieDepense extends BaseEntity {

    public static SensOperation sensImpose(String nom) {
        return switch (nom.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "crédit / prêt", "crédit", "prêt" -> SensOperation.SORTIE;
            case "remboursement" -> SensOperation.ENTREE;
            default -> null;
        };
    }

    @Column(nullable = false, unique = true)
    private String nom;

    @Enumerated(EnumType.STRING)
    @Builder.Default
    private SensOperation sens = SensOperation.SORTIE;

    @Builder.Default
    private boolean necessiteMouvementCaisse = true;

    @Builder.Default
    private boolean necessiteClient = false;

    @Builder.Default
    private Boolean impactBenefice = true;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private StatutEntity statut = StatutEntity.ACTIF;
}
