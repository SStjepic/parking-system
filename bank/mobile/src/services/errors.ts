import copy from '../content/sr.json';
export class ServiceError extends Error {
  constructor(public readonly code: string, message: string) {
    super(message);
    this.name = 'ServiceError';
  }
}

export function errorMessage(error: unknown): string {
  return error instanceof ServiceError
    ? error.message
    : copy.errors.unexpected;
}
