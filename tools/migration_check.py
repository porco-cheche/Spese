#!/usr/bin/env python3
"""SQLite checks using actual migration/DAO statements from Kotlin; not a Room instrumentation test."""
import re, sqlite3
from pathlib import Path
source = (Path(__file__).resolve().parents[1] / 'app/src/main/java/dev/spese/tracker/Data.kt').read_text()
db = sqlite3.connect(':memory:')
db.executescript('''CREATE TABLE expenses(id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, amountCents INTEGER NOT NULL, merchant TEXT NOT NULL, category TEXT NOT NULL, isCash INTEGER NOT NULL, timestamp INTEGER NOT NULL, smsKey TEXT); CREATE UNIQUE INDEX index_expenses_smsKey ON expenses(smsKey); CREATE TABLE merchant_rules(merchant TEXT NOT NULL PRIMARY KEY, category TEXT NOT NULL);''')
db.executemany('INSERT INTO expenses VALUES (?,?,?,?,?,?,?)', [(1,170,'SCONOSCIUTO','Altro',0,1,'v2:1'),(2,519,'SCONOSCIUTO','Spesa',0,2,'v2:2'),(3,690,'ACME','Altro',0,3,'v2:3'),(4,100,'ACME','Altro',1,4,None),(5,100,'PERSONAL','Altro',0,5,'v2:5')])
db.execute("INSERT INTO merchant_rules VALUES ('PERSONAL','Altro')")
for sql in re.findall(r'db\.execSQL\("([^\"]+)"\)',source): db.execute(sql)
count = 0
def check(value):
    global count
    assert value
    count += 1

def query(name, **args):
    sql = re.search(r'@Query\("([^\"]+)"\)\s+suspend fun '+name+r'\(',source).group(1)
    return db.execute(sql,args)
check(db.execute('SELECT COUNT(*) FROM expenses').fetchone()[0]==5)
check(db.execute('SELECT categoryLocked FROM expenses WHERE id=2').fetchone()[0]==1)
check(db.execute('SELECT categoryLocked FROM expenses WHERE id=5').fetchone()[0]==1)
check(db.execute('SELECT SUM(lookupEligible) FROM expenses').fetchone()[0]==0)
check(query('recover',id=1,merchant='TRENITALIA',category='Trasporti',amount=170).rowcount==1)
check(db.execute('SELECT merchant,category FROM expenses WHERE id=1').fetchone()==('TRENITALIA','Trasporti'))
check(query('recover',id=2,merchant='UNICOOP',category='Casa',amount=519).rowcount==1)
check(db.execute('SELECT merchant,category FROM expenses WHERE id=2').fetchone()==('UNICOOP','Spesa'))
check(query('recover',id=1,merchant='BAD',category='Casa',amount=170).rowcount==0)
check(query('recover',id=2,merchant='BAD',category='Casa',amount=999).rowcount==0)
check(query('setCategory',id=3,c='Shopping').rowcount==1)
check(db.execute('SELECT category,categoryLocked FROM expenses WHERE id=3').fetchone()==('Shopping',1))
check(db.execute('SELECT category FROM expenses WHERE id=4').fetchone()[0]=='Altro')
query('editMerchant',id=3,merchant='ACME CORRETTO',category='Casa')
check(db.execute('SELECT merchantLocked,categoryLocked,lookupEligible FROM expenses WHERE id=3').fetchone()==(1,1,0))
check(db.execute('SELECT SUM(amountCents) FROM expenses').fetchone()[0]==1579)
print(f'OK: {count} SQLite checks (migration, amounts, protection of corrections, updates)')
check(db.execute('SELECT COUNT(*) FROM expenses WHERE note = ? AND manualEdited = 0', ('',)).fetchone()[0] == 5)
check(db.execute('SELECT COUNT(*) FROM cash_entries').fetchone()[0] == 0)
check(db.execute('SELECT COUNT(*) FROM custom_categories').fetchone()[0] == 0)
db.execute("INSERT INTO cash_entries(amountCents,timestamp,label,initial) VALUES(10000,100,'Saldo iniziale',1)")
db.execute("INSERT INTO cash_entries(amountCents,timestamp,label,initial) VALUES(-100,101,'Rettifica',0)")
check(db.execute('SELECT SUM(amountCents) FROM cash_entries').fetchone()[0] == 9900)
check(db.execute('SELECT COUNT(*) FROM cash_entries WHERE initial=1').fetchone()[0] == 1)
db.execute("INSERT INTO custom_categories VALUES ('Musica',4280000000,'Svago')")
check(db.execute('SELECT glyph FROM custom_categories WHERE name=?', ('Musica',)).fetchone()[0] == 'Svago')
db.execute("UPDATE expenses SET category='Musica',note='Nota',manualEdited=1 WHERE id=4")
check(db.execute('SELECT category,note,manualEdited,smsKey FROM expenses WHERE id=4').fetchone() == ('Musica','Nota',1,None))
check(db.execute('SELECT SUM(amountCents) FROM expenses').fetchone()[0] == 1579)
print(f'OK: {count} SQLite checks in total, migrations 1→2→3')
check(db.execute("SELECT COUNT(*) FROM expenses WHERE currency='EUR'").fetchone()[0] == 5)
check(db.execute("SELECT COUNT(*) FROM cash_entries WHERE currency='EUR'").fetchone()[0] == 2)
db.execute("INSERT INTO expenses(amountCents,merchant,category,isCash,timestamp,currency) VALUES(500,'TEST','Altro',1,100,'USD')")
check(db.execute("SELECT SUM(amountCents) FROM expenses WHERE currency='EUR'").fetchone()[0] == 1579)
check(db.execute("SELECT SUM(amountCents) FROM expenses WHERE currency='USD'").fetchone()[0] == 500)
db.execute("INSERT INTO cash_entries(amountCents,timestamp,label,initial,currency) VALUES(2000,102,'USD',1,'USD')")
check(query('walletInitialized',currency='EUR').fetchone()[0] == 1)
check(query('walletInitialized',currency='USD').fetchone()[0] == 1)
check(query('walletInitialized',currency='GBP').fetchone()[0] == 0)
print(f'OK: {count} SQLite checks total, migrations 1→2→3→4')

db.commit()
db.execute('PRAGMA foreign_keys=ON')
# --- Schema v5: recurring templates, generations, category limits, SMS tombstones ---
check(db.execute("SELECT COUNT(*) FROM recurring_expenses").fetchone()[0] == 0)
# Two identical subscriptions coexist thanks to stable ids.
db.execute("INSERT INTO recurring_expenses(id,merchant,amountCents,category,isCash,currency,dayOfMonth,lastYearMonth) VALUES(42,'NETFLIX',1299,'Svago',0,'EUR',5,'2026-11')")
db.execute("INSERT INTO recurring_expenses(id,merchant,amountCents,category,isCash,currency,dayOfMonth,lastYearMonth) VALUES(43,'NETFLIX',1299,'Svago',0,'EUR',5,'2026-11')")
check(db.execute("SELECT COUNT(*) FROM recurring_expenses WHERE merchant='NETFLIX'").fetchone()[0] == 2)
# Generation marker is unique per (recurringId, yearMonth): a second insert is ignored.
db.execute("INSERT INTO expenses(amountCents,merchant,category,isCash,timestamp,currency) VALUES(1299,'NETFLIX','Svago',0,200,'EUR')")
gen_expense = db.execute("SELECT MAX(id) FROM expenses").fetchone()[0]
check(db.execute("INSERT OR IGNORE INTO recurring_generations VALUES(42,'2026-12',?)", (gen_expense,)).rowcount == 1)
check(db.execute("INSERT OR IGNORE INTO recurring_generations VALUES(42,'2026-12',?)", (gen_expense,)).rowcount == 0)
check(db.execute("INSERT OR IGNORE INTO recurring_generations VALUES(43,'2026-12',?)", (gen_expense,)).rowcount == 1)
# Category limits are keyed by (currency, category).
db.execute("INSERT INTO category_limits VALUES('EUR','Svago',5000)")
db.execute("INSERT OR REPLACE INTO category_limits VALUES('EUR','Svago',6000)")
check(db.execute("SELECT limitCents FROM category_limits WHERE currency='EUR' AND category='Svago'").fetchone()[0] == 6000)
# Tombstones are unique per smsKey and queryable through the DAO statement.
db.execute("INSERT OR IGNORE INTO sms_tombstones VALUES('v2:deleted',123)")
check(db.execute("INSERT OR IGNORE INTO sms_tombstones VALUES('v2:deleted',124)").rowcount == 0)
check(query('isTombstoned',key='v2:deleted').fetchone()[0] == 1)
check(query('isTombstoned',key='v2:other').fetchone()[0] == 0)
# Deleting a template cascades to its generation markers, not to expenses.
db.execute("DELETE FROM recurring_expenses WHERE id=42")
check(db.execute("SELECT COUNT(*) FROM recurring_generations WHERE recurringId=42").fetchone()[0] == 0)
check(db.execute("SELECT COUNT(*) FROM expenses WHERE id=?", (gen_expense,)).fetchone()[0] == 1)
print(f'OK: {count} SQLite checks total, migrations 1→2→3→4→5')
