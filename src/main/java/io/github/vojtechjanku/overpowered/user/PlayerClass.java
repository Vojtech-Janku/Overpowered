package io.github.vojtechjanku.overpowered.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;


@Entity
@Table(name = "player_class")
public class PlayerClass {
    
    @Id
    private String code;

    @Column(nullable = false)
    private String name;

    /** One line of flavour for the class card; null until written (V6). */
    private String tagline;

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
}
