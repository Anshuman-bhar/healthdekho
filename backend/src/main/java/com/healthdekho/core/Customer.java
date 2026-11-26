package com.healthdekho.core;

import jakarta.persistence.*;
import java.time.LocalDate;

@Entity
@Table(name = "customer")
public class Customer {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String email;
    private String passwordHash;
    private String name;
    private LocalDate dob;
    private String contact;
    private boolean active;

    protected Customer() {}
    public Long getId() { return id; }
    public String getEmail() { return email; }
    public String getPasswordHash() { return passwordHash; }
    public String getName() { return name; }
    public LocalDate getDob() { return dob; }
    public String getContact() { return contact; }
    public boolean isActive() { return active; }
}
