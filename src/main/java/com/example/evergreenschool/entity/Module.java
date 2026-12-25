package com.example.evergreenschool.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "modules")
public class Module {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "module_key", nullable = false,
            unique = true, length = 100)
    private String moduleKey;

    @Column(name = "module_name", nullable = false,
            length = 150)
    private String moduleName;

    @Column(nullable = false, length = 20)
    private String status;
}