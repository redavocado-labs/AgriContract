const { createHash, randomInt, randomUUID } = require('crypto');

async function request(bru, config, expected) {
  const response = await bru.sendRequest({
    timeout: 5000,
    validateStatus: () => true,
    ...config,
  });
  if (expected !== undefined && response.status !== expected) {
    throw new Error(`${config.method || 'GET'} ${new URL(config.url).pathname}: expected ${expected}, received ${response.status} ${response.data?.code || ''}`);
  }
  return response;
}

async function poll(read, accept, label, attempts = 30) {
  let result;
  for (let attempt = 0; attempt < attempts; attempt++) {
    result = await read();
    if (accept(result)) return result;
    if (attempt + 1 < attempts) await new Promise((resolve) => setTimeout(resolve, 2000));
  }
  throw new Error(`Timed out waiting for ${label} after ${attempts} attempts`);
}

function variable(bru, name) {
  return bru.getVar(name) ?? bru.getEnvVar(name);
}

function tokenUrl(bru) {
  return `${variable(bru, 'keycloak_url')}/realms/${variable(bru, 'realm')}/protocol/openid-connect`;
}

async function exchange(bru, fields) {
  const response = await request(bru, {
    method: 'POST',
    url: tokenUrl(bru) + '/token',
    data: new URLSearchParams({ client_id: variable(bru, 'client_id'), ...fields }).toString(),
    headers: { 'content-type': 'application/x-www-form-urlencoded' },
  }, 200);
  if (!response.data.access_token || response.data.token_type !== 'Bearer') {
    throw new Error('Keycloak response is missing a bearer access token');
  }
  return response.data.access_token;
}

function claims(token) {
  return JSON.parse(Buffer.from(token.split('.')[1], 'base64url').toString());
}

async function token(bru, role) {
  const accessToken = await exchange(bru, {
    grant_type: 'password',
    username: variable(bru, role + '_username'),
    password: variable(bru, role + '_password'),
  });
  bru.setVar(role + '_token', accessToken);
  return accessToken;
}

// The Keycloakify theme (#665) draws its forms in the browser, so the page has no <form action>: the URLs are in
// the kcContext script as JSON strings ("loginAction": "..."). The HTML regexes stay for the stock theme.
function kcContextUrl(html, key) {
  const quoted = html.match(new RegExp(`"${key}"\\s*:\\s*("(?:[^"\\\\]|\\\\.)*")`))?.[1];
  return quoted === undefined ? undefined : JSON.parse(quoted);
}

async function browserLogin(bru, credentials, register = false) {
  const redirectUri = 'http://localhost:5173/bruno-callback';
  const verifier = randomUUID() + randomUUID();
  const state = randomUUID();
  const params = new URLSearchParams({
    client_id: variable(bru, 'client_id'),
    response_type: 'code',
    scope: 'openid',
    redirect_uri: redirectUri,
    state,
    code_challenge: createHash('sha256').update(verifier).digest('base64url'),
    code_challenge_method: 'S256',
    prompt: 'login',
  });
  const page = await request(bru, { url: tokenUrl(bru) + '/auth?' + params, maxRedirects: 0 }, 200);
  const cookies = new Map();
  const rememberCookies = (response) => {
    for (const header of response.headers['set-cookie'] || []) {
      const pair = header.split(';', 1)[0];
      cookies.set(pair.split('=', 1)[0], pair);
    }
  };
  const cookieHeader = () => [...cookies.values()].join('; ');
  const localLink = (link) => {
    const url = new URL(link.replaceAll('&amp;', '&'), tokenUrl(bru));
    if (url.origin !== new URL(tokenUrl(bru)).origin) throw new Error('Unexpected Keycloak form origin');
    return url.href;
  };

  rememberCookies(page);
  let html = page.data;
  if (register) {
    const link = kcContextUrl(html, 'registrationUrl')
      ?? html.match(/href="([^"]+login-actions\/registration[^"]*)"/)?.[1];
    if (!link) throw new Error('Keycloak registration link is missing');
    const registration = await request(bru, {
      url: localLink(link),
      headers: { cookie: cookieHeader() },
      maxRedirects: 0,
    }, 200);
    rememberCookies(registration);
    html = registration.data;
  }
  const action = kcContextUrl(html, register ? 'registrationAction' : 'loginAction')
    ?? html.match(/<form[^>]*action="([^"]+login-actions\/(?:authenticate|registration)[^"]*)"/)?.[1];
  if (!action) throw new Error('Keycloak form action is missing');
  const submitted = await request(bru, {
    method: 'POST',
    url: localLink(action),
    data: new URLSearchParams(credentials).toString(),
    headers: { cookie: cookieHeader(), 'content-type': 'application/x-www-form-urlencoded' },
    maxRedirects: 0,
  }, 302);
  const redirected = new URL(submitted.headers.location);
  const code = redirected.searchParams.get('code');
  if (!code || redirected.searchParams.get('state') !== state ||
      redirected.origin + redirected.pathname !== redirectUri) {
    throw new Error('Keycloak did not return an authorization code for this session');
  }
  return exchange(bru, {
    grant_type: 'authorization_code', code, redirect_uri: redirectUri, code_verifier: verifier,
  });
}

function gateway(bru, path, role, options = {}) {
  return request(bru, {
    ...options,
    url: variable(bru, 'base_url') + path,
    headers: {
      ...(role && { Authorization: 'Bearer ' + variable(bru, role + '_token') }),
      ...options.headers,
    },
  });
}

/*
 * MailHog keeps the raw message: the Vietnamese mails (D146) carry an RFC 2047
 * subject and a quoted-printable body. These read them as a mail client does.
 */
function qpBytes(text) {
  return Buffer.from(text.replace(/=\r?\n/g, '')
    .replace(/=([0-9A-F]{2})/gi, (_, hex) => String.fromCharCode(parseInt(hex, 16))), 'latin1');
}

function mailSubject(message) {
  return (message.Content?.Headers?.Subject?.[0] ?? '')
    .replace(/\?=\s+=\?/g, '?==?')
    .replace(/=\?[^?]+\?([QB])\?([^?]*)\?=/gi, (_, kind, text) => (kind.toUpperCase() === 'B'
      ? Buffer.from(text, 'base64')
      : qpBytes(text.replace(/_/g, ' '))).toString('utf8'));
}

function mailText(message) {
  const encoding = (message.Content?.Headers?.['Content-Transfer-Encoding']?.[0] ?? '7bit').toLowerCase();
  const body = message.Content?.Body ?? '';
  const bytes = encoding === 'quoted-printable' ? qpBytes(body)
    : encoding === 'base64' ? Buffer.from(body, 'base64') : Buffer.from(body, 'utf8');
  return bytes.toString('utf8').replace(/\r\n/g, '\n');
}

async function mailCode(bru, email, subject, matchBody = () => true) {
  const response = await poll(async () => {
    return request(bru, {
      url: variable(bru, 'mailhog_url') + '/api/v2/search?' +
        new URLSearchParams({ kind: 'to', query: email, limit: '100' }),
    }, 200);
  }, ({ data }) => data.items?.some((message) =>
    mailSubject(message) === subject && matchBody(mailText(message))),
  'MailHog message for ' + email);
  const message = response.data.items.find((item) =>
    mailSubject(item) === subject && matchBody(mailText(item)));
  const code = mailText(message).match(/^\s*([0-9]{6})\s*$/m)?.[1];
  if (!code) throw new Error('MailHog message is missing the OTP');
  return code;
}

/*
 * Registration needs a phone verified by an SMS code (D141). With SMS_ADAPTER=mailhog each SMS is mailed to
 * <number>@sms.local. A number belongs to one account, so every run takes a new one.
 */
async function verifiedPhone(bru, accessToken) {
  const phone = '849' + String(randomInt(1e8)).padStart(8, '0');
  const post = (path, data, expected) => request(bru, {
    method: 'POST',
    url: variable(bru, 'base_url') + '/api/v1/users/me/phone-verification' + path,
    data,
    headers: { Authorization: 'Bearer ' + accessToken },
  }, expected);
  await post('', { phone }, 202);
  await post('/confirm', { code: await mailCode(bru, phone + '@sms.local', 'SMS') }, 200);
  return phone;
}

module.exports = { browserLogin, claims, gateway, mailCode, mailSubject, mailText, poll, request, token, variable, verifiedPhone };

async function fixture(bru, folder, items) {
  for (const [name, expected] of items) {
    const response = await bru.runRequest(folder + '/' + name);
    if (!response || !(Array.isArray(expected) ? expected : [expected]).includes(response.status)) {
      throw new Error(`Fixture ${name} returned ${response?.status ?? 'no response'} ${response?.data?.code ?? ''}`);
    }
  }
}

async function listingFixture(bru) {
  const provided = variable(bru, 'shared_listing_id');
  if (provided) {
    bru.setVar('listing_id', provided);
  } else {
    await fixture(bru, 'e2e/bf02-plot-listing', [
      ['010-coffee-category', 200], ['020-create-product', 201], ['030-register-plot', 201],
      ['040-plot-eligible', 200], ['050-create-listing', 201], ['060-edit-listing', 200], ['070-public-listing', 200],
    ]);
  }
  if (!bru.getVar('listing_id')) throw new Error('Missing fixture listing ID');
}
// A 1x1 PNG uploaded as a product image (uploadProductImage, #839): a product only takes images its seller uploaded.
async function productImage(bru, url, headers) {
  const png = Buffer.from(
    'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==',
    'base64',
  );
  const response = await request(bru, {
    method: 'POST',
    url: url + '/api/v1/product-images',
    data: png,
    headers: {
      ...headers,
      'content-type': 'image/png',
      'content-length': String(png.length),
      'idempotency-key': randomUUID(),
    },
  }, 202);
  return response.data.imageUrl;
}

module.exports.fixture = fixture;
module.exports.productImage = productImage;
module.exports.listingFixture = listingFixture;
