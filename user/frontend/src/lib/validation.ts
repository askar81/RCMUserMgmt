import type { User, UserInput } from '../types'

export type FormErrors = Partial<Record<keyof UserInput, string>>

const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/
const EMPLOYEE_ID_RE = /^EMP-\d{4,6}$/
const NAME_RE = /^[\p{L}][\p{L}'’ .-]*$/u
const USERNAME_RE = /^[a-z0-9._-]{3,32}$/

/**
 * Validates a user form. `existing` is used for uniqueness checks; `editingId` excludes the user being edited.
 * Mirrors the backend rules (AccessService.validate) so most errors show before submitting.
 */
export function validateUser(input: UserInput, existing: User[], editingId?: string): FormErrors {
  const errors: FormErrors = {}
  const others = existing.filter((u) => u.id !== editingId)

  const username = input.username.trim().toLowerCase()
  if (!username) errors.username = 'Username is required.'
  else if (!USERNAME_RE.test(username)) errors.username = 'Use 3–32 lowercase letters, digits, dots, dashes or underscores.'
  else if (others.some((u) => u.username.toLowerCase() === username)) errors.username = 'This username is already taken.'

  const firstName = input.firstName.trim()
  if (!firstName) errors.firstName = 'First name is required.'
  else if (!NAME_RE.test(firstName)) errors.firstName = 'First name contains invalid characters.'
  else if (firstName.length > 50) errors.firstName = 'First name must be 50 characters or fewer.'

  const lastName = input.lastName.trim()
  if (!lastName) errors.lastName = 'Last name is required.'
  else if (!NAME_RE.test(lastName)) errors.lastName = 'Last name contains invalid characters.'
  else if (lastName.length > 50) errors.lastName = 'Last name must be 50 characters or fewer.'

  const email = input.email.trim().toLowerCase()
  if (!email) errors.email = 'Email is required.'
  else if (!EMAIL_RE.test(email)) errors.email = 'Enter a valid email address (e.g. name@organization.com).'
  else if (others.some((u) => u.email.toLowerCase() === email)) errors.email = 'A user with this email already exists.'

  const employeeId = input.employeeId.trim().toUpperCase()
  if (!employeeId) errors.employeeId = 'Employee ID is required.'
  else if (!EMPLOYEE_ID_RE.test(employeeId)) errors.employeeId = 'Use the format EMP-1234 (4–6 digits).'
  else if (others.some((u) => u.employeeId.toUpperCase() === employeeId)) errors.employeeId = 'This Employee ID is already assigned.'

  if (!input.department) errors.department = 'Select a department.'
  if (!input.roleId) errors.roleId = 'Select a role.'
  if (!input.allClients && input.clientCodes.length === 0) errors.clientCodes = 'Select at least one client, or grant access to all clients.'

  return errors
}

export function normalizeUserInput(input: UserInput): UserInput {
  return {
    username: input.username.trim().toLowerCase(),
    firstName: input.firstName.trim(),
    lastName: input.lastName.trim(),
    email: input.email.trim().toLowerCase(),
    employeeId: input.employeeId.trim().toUpperCase(),
    department: input.department,
    roleId: input.roleId,
    allClients: input.allClients,
    clientCodes: input.allClients ? [] : [...new Set(input.clientCodes.map((c) => c.trim().toUpperCase()).filter(Boolean))].sort(),
  }
}
