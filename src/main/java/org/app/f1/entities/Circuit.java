package org.app.f1.entities;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.List;

@Entity
@Table(
        name = "circuits",
        uniqueConstraints ={
                @UniqueConstraint(
                        columnNames = {"circuit_key", "year"}
                )
        }
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class Circuit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long circuitId;

    @Column(nullable = false)
    @EqualsAndHashCode.Include
    private Integer year;

    @Column(name = "circuit_key", nullable = false)
    @EqualsAndHashCode.Include
    private Integer circuitKey;

    private double rotation;

    @JdbcTypeCode(SqlTypes.JSON) @Column(columnDefinition = "jsonb")
    private double[] x;

    @JdbcTypeCode(SqlTypes.JSON) @Column(columnDefinition = "jsonb")
    private double[] y;

    @JdbcTypeCode(SqlTypes.JSON) @Column(columnDefinition = "jsonb")
    private List<Corner> corners;
}
