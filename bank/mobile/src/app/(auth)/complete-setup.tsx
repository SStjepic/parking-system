import { useState } from 'react';
import { Text, View } from 'react-native';
import * as Linking from 'expo-linking';
import copy from '@/content/sr.json';
import { useAuth } from '@/auth/AuthProvider';
import { Button } from '@/components/Button';
import { ErrorView } from '@/components/ErrorView';
import { Screen } from '@/components/Screen';
import { customerPortalUrl } from '@/services';
import { ui } from '@/theme/tokens';

export default function CompleteSetup() {
  const { cancelMfa } = useAuth();
  const [error, setError] = useState<string | null>(null);
  async function openPortal() {
    try { await Linking.openURL(customerPortalUrl); }
    catch { setError(copy.errors.openPortal); }
  }
  return <Screen><View style={ui.row}>
    <Text style={ui.title}>{copy.setup.title}</Text><Text style={ui.body}>{copy.setup.instruction}</Text>
    <Button title={copy.setup.openPortal} onPress={() => void openPortal()} />
    <ErrorView message={error} />
    <Button title={copy.setup.back} onPress={cancelMfa} secondary />
  </View></Screen>;
}
