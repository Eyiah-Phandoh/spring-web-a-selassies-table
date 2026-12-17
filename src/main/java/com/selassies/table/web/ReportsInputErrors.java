package com.selassies.table.web;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a controller whose unreadable requests are answered with the input at fault named in
 * {@code fields}. Use it on every new controller. The older ones go without, because the booking app
 * relies on the error body they return today.
 */
@Documented
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface ReportsInputErrors {
}
