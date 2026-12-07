package com.csen503.chat.store;

import org.springframework.data.jpa.repository.JpaRepository;

/** Spring generates save(), findById(), existsById(), findAll()... automatically. */
public interface UserRepository extends JpaRepository<UserAccount, String> {
}