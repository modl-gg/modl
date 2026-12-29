import { useState } from 'react';
import { useAuth } from '@/app/session/use-auth';

export function usePasskeySignIn(onSignedIn: () => void, secondFactorChallenge?: string) {
  const { loginWithPasskey } = useAuth();
  const [pending, setPending] = useState(false);

  const signIn = async (): Promise<void> => {
    setPending(true);
    try {
      if (await loginWithPasskey(secondFactorChallenge)) onSignedIn();
    } finally {
      setPending(false);
    }
  };

  return { pending, signIn };
}
