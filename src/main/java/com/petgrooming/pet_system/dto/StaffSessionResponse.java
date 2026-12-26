package com.petgrooming.pet_system.dto;

import com.petgrooming.pet_system.model.User;

import java.util.List;

/**
 * 這台裝置目前登入的員工，以及可以切換過去的其他人（不含自己）。
 */
public record StaffSessionResponse(Person current, List<Person> candidates) {

    public record Person(Long id, String name, boolean admin) {

        public static Person of(User user) {
            String name = user.getName();
            return new Person(user.getId(), name == null || name.isBlank() ? user.getUsername() : name, user.isAdmin());
        }
    }

    public static StaffSessionResponse of(User current, List<User> switchable) {
        return new StaffSessionResponse(Person.of(current), switchable.stream()
                .filter(u -> !u.getId().equals(current.getId()))
                .map(Person::of)
                .toList());
    }
}
