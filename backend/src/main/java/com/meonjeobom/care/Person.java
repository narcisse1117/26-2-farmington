package com.meonjeobom.care;

/** 자녀(guardian)나 당번(helper). role 예: "딸", "아들", "통장", "이웃" */
public record Person(long id, String name, String role) {}
