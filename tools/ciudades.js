// Genera app/src/main/assets/ciudades.bin a partir del paquete npm all-the-cities (datos de GeoNames, CC BY 4.0).
// Uso: npm install all-the-cities && node tools/ciudades.js app/src/main/assets/ciudades.bin
const fs = require('fs')
const ciudades = require(process.env.CIUDADES || 'all-the-cities')
const ESTADOS = { '01': 'Aguascalientes', '02': 'Baja California', '03': 'Baja California Sur', '04': 'Campeche', '05': 'Chiapas', '06': 'Chihuahua', '07': 'Coahuila', '08': 'Colima', '09': 'Ciudad de México', '10': 'Durango', '11': 'Guanajuato', '12': 'Guerrero', '13': 'Hidalgo', '14': 'Jalisco', '15': 'Estado de México', '16': 'Michoacán', '17': 'Morelos', '18': 'Nayarit', '19': 'Nuevo León', '20': 'Oaxaca', '21': 'Puebla', '22': 'Querétaro', '23': 'Quintana Roo', '24': 'San Luis Potosí', '25': 'Sinaloa', '26': 'Sonora', '27': 'Tabasco', '28': 'Tamaulipas', '29': 'Tlaxcala', '30': 'Veracruz', '31': 'Yucatán', '32': 'Zacatecas' }
const NOMBRES = { 'MX|León de los Aldama': 'León', 'MX|Mexico City': 'Ciudad de México', 'MX|Santiago de Querétaro': 'Querétaro', 'MX|Oaxaca': 'Oaxaca de Juárez', 'MX|Crucecita': 'La Crucecita', 'US|New York City': 'Nueva York', 'GB|London': 'Londres', 'FR|Paris': 'París', 'IT|Rome': 'Roma', 'IT|Florence': 'Florencia', 'IT|Venice': 'Venecia', 'IT|Milan': 'Milán', 'DE|Berlin': 'Berlín', 'DE|Munich': 'Múnich', 'PT|Lisbon': 'Lisboa', 'NL|Amsterdam': 'Ámsterdam', 'BE|Brussels': 'Bruselas', 'AT|Vienna': 'Viena', 'CZ|Prague': 'Praga', 'GR|Athens': 'Atenas', 'JP|Tokyo': 'Tokio', 'CU|Havana': 'La Habana', 'CN|Beijing': 'Pekín', 'RU|Moscow': 'Moscú', 'TR|Istanbul': 'Estambul', 'EG|Cairo': 'El Cairo', 'ES|Sevilla': 'Sevilla', 'CH|Geneva': 'Ginebra', 'PL|Warsaw': 'Varsovia', 'DK|Copenhagen': 'Copenhague', 'SE|Stockholm': 'Estocolmo' }
const sel = ciudades.filter(c => c.population >= 5000 && c.featureCode !== 'PPLX')
const partes = []
const n = Buffer.alloc(4); n.writeInt32BE(sel.length); partes.push(n)
for (const c of sel) {
  const nombre = Buffer.from(NOMBRES[c.country + '|' + c.name] || c.name)
  const b = Buffer.alloc(16)
  b.writeInt32BE(Math.round(c.loc.coordinates[1] * 1e4), 0)
  b.writeInt32BE(Math.round(c.loc.coordinates[0] * 1e4), 4)
  b.writeInt32BE(c.population, 8)
  b.write(c.country, 12, 'latin1')
  b.writeUInt16BE(nombre.length, 14)
  // Solo México lleva estado; en el resto del mundo se muestra el país.
  const estado = Buffer.from(c.country === 'MX' ? ESTADOS[c.adminCode] || '' : '')
  partes.push(b, nombre, Buffer.from([estado.length]), estado)
}
fs.writeFileSync(process.argv[2], Buffer.concat(partes))
console.log(sel.length, 'ciudades')
