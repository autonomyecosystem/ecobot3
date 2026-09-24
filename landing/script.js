'use strict';
document.documentElement.classList.add('js');

const menu = document.querySelector('.menu-toggle');
const navigation = document.querySelector('#navigation');
if (menu && navigation) {
  const closeMenu = () => {
    menu.setAttribute('aria-expanded', 'false');
    navigation.classList.remove('is-open');
  };
  menu.addEventListener('click', () => {
    const open = menu.getAttribute('aria-expanded') !== 'true';
    menu.setAttribute('aria-expanded', String(open));
    navigation.classList.toggle('is-open', open);
  });
  navigation.addEventListener('click', event => {
    if (event.target.closest('a')) closeMenu();
  });
  document.addEventListener('keydown', event => {
    if (event.key === 'Escape' && menu.getAttribute('aria-expanded') === 'true') {
      closeMenu();
      menu.focus();
    }
  });
  document.addEventListener('click', event => {
    if (!event.target.closest('.site-header')) closeMenu();
  });
}

const tabs = [...document.querySelectorAll('[data-part]')];
const illustration = document.querySelector('.robot-art');
const description = document.querySelector('#part-description');
const descriptions = {
  all: 'Un’illustrazione dell’idea: ogni gruppo dà al suo robot una forma diversa.',
  chassis: 'Il telaio: materiali di recupero selezionati diventano una struttura per ruote e componenti.',
  electronics: 'I circuiti: ESP8266 riceve i comandi; il driver controlla i motori. Cablaggi verificati dall’adulto.',
  code: 'Il codice: il firmware ECOBOT-3 trasforma i comandi Wi-Fi in movimento e azioni.'
};
function selectPart(tab) {
  for (const candidate of tabs) {
    const selected = candidate === tab;
    candidate.setAttribute('aria-selected', String(selected));
    candidate.tabIndex = selected ? 0 : -1;
  }
  illustration.dataset.activePart = tab.dataset.part;
  description.textContent = descriptions[tab.dataset.part];
  description.setAttribute('aria-labelledby', tab.id);
}
for (const [index, tab] of tabs.entries()) {
  tab.addEventListener('click', () => selectPart(tab));
  tab.addEventListener('keydown', event => {
    let next;
    if (event.key === 'ArrowRight') next = (index + 1) % tabs.length;
    else if (event.key === 'ArrowLeft') next = (index + tabs.length - 1) % tabs.length;
    else if (event.key === 'Home') next = 0;
    else if (event.key === 'End') next = tabs.length - 1;
    else return;
    event.preventDefault();
    selectPart(tabs[next]);
    tabs[next].focus();
  });
}
if (tabs.length) document.querySelector('.part-tabs').hidden = false;
