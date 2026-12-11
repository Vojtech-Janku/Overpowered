package io.github.vojtechjanku.overpowered.user;

import io.github.vojtechjanku.overpowered.progression.Stat;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;


@Entity
@Table(name = "player_class")
public class PlayerClass {
    
    @Id
    private String code;

    @Column(nullable = false)
    private String name;

    /** The class's thesis from the spec (V9). */
    private String tagline;

    /** What a new habit or quest trains when the player ticks no stat (V9). */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Stat mainStat;

    protected PlayerClass() { }   // Hibernate needs this to build objects from rows

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getTagline() {
        return tagline;
    }

    public Stat getMainStat() {
        return mainStat;
    }
}
