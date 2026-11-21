package io.github.vojtechjanku.overpowered.user;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "app_user")
public class Activity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column 
    private Long user_id;

    @Column 
    private String activity_type_code;

    @Column 
    private float amount; 

    @Column 
    private Long client_request_id;

    @Column 
    private Instant created_at;

    public Long getId() {
        return id;
    }

    public Long getUser_id() {
        return user_id;
    }

    public String getActivity_type_code() {
        return activity_type_code;
    }

    public float getAmount() {
        return amount;
    }

    public Long getClient_request_id() {
        return client_request_id;
    }

    public Instant getCreated_at() {
        return created_at;
    }

}
