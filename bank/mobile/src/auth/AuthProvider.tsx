import copy from '@/content/sr.json';
import { createContext, useCallback, useContext, useEffect, useRef, useState, type PropsWithChildren } from 'react';
import { AppState } from 'react-native';
import { authService, setSessionInvalidator } from '@/services';
import type { AuthChallenge, Session } from '@/services/contracts';
import { ServiceError } from '@/services/errors';
import { sessionStorage } from './session.storage';

type AuthContextValue = {
  session: Session | null;
  challenge: AuthChallenge | null;
  loading: boolean;
  startupError: string | null;
  restore: () => Promise<void>;
  signIn: (username: string, password: string) => Promise<void>;
  finishMfa: (code: string) => Promise<void>;
  cancelMfa: () => void;
  signOut: () => Promise<void>;
};

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: PropsWithChildren) {
  const [session, setSession] = useState<Session | null>(null);
  const [challenge, setChallenge] = useState<AuthChallenge | null>(null);
  const [loading, setLoading] = useState(true);
  const [startupError, setStartupError] = useState<string | null>(null);
  const generation = useRef(0);

  const restore = useCallback(() => {
    const current = ++generation.current;
    return sessionStorage.read()
      .then((token) => token ? authService.restoreSession(token) : null)
      .then((restored) => {
        if (current === generation.current) { setSession(restored); setStartupError(null); }
      })
      .catch(async (error: unknown) => {
        if (current !== generation.current) return;
        if (error instanceof ServiceError && error.code === 'UNAUTHORIZED') {
          setSession(null);
          try { await sessionStorage.clear(); }
          catch { setStartupError(copy.errors.sessionClear); }
        } else {
          setStartupError(copy.errors.sessionLoad);
        }
      })
      .finally(() => { if (current === generation.current) setLoading(false); });
  }, []);

  useEffect(() => { void restore(); }, [restore]);

  useEffect(() => setSessionInvalidator(() => {
    generation.current++;
    setLoading(false);
    setStartupError(null);
    setSession(null);
    setChallenge(null);
    void sessionStorage.clear().catch(() => setStartupError(copy.errors.sessionClear));
  }), []);

  useEffect(() => {
    if (!session) return;
    function expire() {
      if (Date.parse(session!.expiresAt) <= Date.now()) {
        generation.current++;
        setSession(null);
        setChallenge(null);
        void sessionStorage.clear().catch(() => {
          setStartupError(copy.errors.expiredSessionClear);
        });
      }
    }
    const timeout = setTimeout(expire, Math.max(0, Date.parse(session.expiresAt) - Date.now()));
    const subscription = AppState.addEventListener('change', (state) => { if (state === 'active') { expire(); void restore(); } });
    return () => { clearTimeout(timeout); subscription.remove(); };
  }, [session, restore]);

  async function signIn(username: string, password: string) {
    const current = ++generation.current;
    const next = await authService.signIn(username, password);
    if (current === generation.current) setChallenge(next);
  }

  async function finishMfa(code: string) {
    if (!challenge) throw new ServiceError('INVALID_STEP', copy.errors.restartSignIn);
    const current = generation.current;
    const next = await authService.verifyMfa(challenge, code);
    if (current !== generation.current) return;
    await sessionStorage.write(next);
    if (current !== generation.current) { await sessionStorage.clear(); return; }
    setSession(next);
    setChallenge(null);
  }

  function cancelMfa() { generation.current++; setChallenge(null); }

  async function signOut() {
    generation.current++;
    setSession(null);
    setChallenge(null);
    try { await sessionStorage.clear(); }
    catch { setStartupError(copy.errors.signOutClear); }
  }

  async function retryRestore() {
    setLoading(true);
    setStartupError(null);
    await restore();
  }

  return <AuthContext.Provider value={{ session, challenge, loading, startupError, restore: retryRestore,
    signIn, finishMfa, cancelMfa, signOut }}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const context = useContext(AuthContext);
  if (!context) throw new Error('useAuth requires AuthProvider');
  return context;
}
