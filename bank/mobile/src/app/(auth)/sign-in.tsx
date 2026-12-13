import copy from '@/content/sr.json';
import { useRef, useState } from 'react';
import { Text, View } from 'react-native';
import { useAuth } from '@/auth/AuthProvider';
import { Button } from '@/components/Button';
import { ErrorView } from '@/components/ErrorView';
import { Screen } from '@/components/Screen';
import { TextField } from '@/components/TextField';
import { errorMessage } from '@/services/errors';
import { ui } from '@/theme/tokens';

export default function SignIn() {
  const { signIn } = useAuth();
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const pending = useRef(false);

  async function submit() {
    if (pending.current) return;
    if (!username.trim() || !password) { setError(copy.errors.missingCredentials); return; }
    pending.current = true;
    setBusy(true); setError(null);
    try { await signIn(username, password); setPassword(''); }
    catch (cause) { setError(errorMessage(cause)); }
    finally { pending.current = false; setBusy(false); }
  }

  return <Screen>
    <View style={ui.row}><Text style={ui.title}>{copy.signIn.title}</Text>
      <Text style={ui.subtitle}>{copy.signIn.subtitle}</Text></View>
    <View style={ui.card}>
      <TextField label={copy.signIn.email} placeholder={copy.signIn.emailPlaceholder} value={username} onChangeText={setUsername}
        keyboardType="email-address" autoComplete="username" editable={!busy} />
      <TextField label={copy.signIn.password} placeholder={copy.signIn.passwordPlaceholder} value={password} onChangeText={setPassword}
        secureTextEntry autoComplete="current-password" editable={!busy} onSubmitEditing={() => void submit()} />
      <ErrorView message={error} />
      <Button title={copy.signIn.submit} loading={busy} onPress={() => void submit()} />
    </View>
  </Screen>;
}
