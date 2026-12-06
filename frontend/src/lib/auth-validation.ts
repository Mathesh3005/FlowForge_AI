import type { AuthField } from "./api-errors";

export type AuthFormErrors = Partial<Record<AuthField, string>>;

const emailPattern = /^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$/;

function validateEmail(email: string): string | undefined {
  const normalizedEmail = email.trim();
  if (!normalizedEmail) {
    return "Email is required.";
  }
  if (normalizedEmail.length > 320) {
    return "Email cannot exceed 320 characters.";
  }
  if (!emailPattern.test(normalizedEmail)) {
    return "Email must be valid.";
  }
  return undefined;
}

export function validateLogin(email: string, password: string): AuthFormErrors {
  const errors: AuthFormErrors = {};
  const emailError = validateEmail(email);
  if (emailError) errors.email = emailError;
  if (!password.trim()) errors.password = "Password is required.";
  return errors;
}

export function validateRegistration(
  displayName: string,
  email: string,
  password: string,
): AuthFormErrors {
  const errors: AuthFormErrors = {};
  const normalizedName = displayName.trim();
  const emailError = validateEmail(email);

  if (!normalizedName) {
    errors.displayName = "Display name is required.";
  } else if (normalizedName.length > 160) {
    errors.displayName = "Display name cannot exceed 160 characters.";
  }
  if (emailError) errors.email = emailError;
  if (!password.trim()) {
    errors.password = "Password is required.";
  } else if (password.length < 12) {
    errors.password = "Password must contain at least 12 characters.";
  } else if (new TextEncoder().encode(password).length > 72) {
    errors.password = "Password must not exceed 72 UTF-8 bytes.";
  }
  return errors;
}
