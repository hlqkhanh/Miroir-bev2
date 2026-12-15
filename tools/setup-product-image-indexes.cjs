// Additive indexes only. Default mode inspects; --apply creates missing indexes.
const fs = require('node:fs');
const path = require('node:path');
const { createRequire } = require('node:module');
const root = path.resolve(__dirname, '..');
const requireBackend = createRequire(path.resolve(root, '../miroir/backend/package.json'));
const { MongoClient } = requireBackend('mongodb');
const env = requireBackend('dotenv').parse(fs.readFileSync(path.resolve(root, '../miroir/backend/.env')));
const uri = env.MONGODB_URI || env.MONGO_URI;
if (!uri || !env.MONGODB_DB_NAME) throw Error('Existing backend MongoDB configuration is required');
const client = new MongoClient(uri, { serverSelectionTimeoutMS: 15000 });
const apply = process.argv.includes('--apply');
(async () => {
    await client.connect();
    const db = client.db(env.MONGODB_DB_NAME);
    const specification = JSON.parse(fs.readFileSync(path.join(root, 'deploy/atlas/products-image-vector-index.json')));
    specification.name = env.MONGODB_PRODUCT_IMAGE_VECTOR_INDEX || specification.name;
    specification.definition.fields[0].numDimensions = Number(env.PRODUCT_IMAGE_EMBEDDING_DIMENSIONS || 768);
    const existing = await db.collection('products').listSearchIndexes(specification.name).toArray();
    if (existing.length && existing[0].latestDefinition?.fields?.find(field => field.path === 'imageEmbedding')?.numDimensions
            !== specification.definition.fields[0].numDimensions) throw Error('Existing image index dimensions do not match; manual migration required');
    const created = [];
    if (apply) {
        await db.collection('product_image_jobs').createIndex({ status: 1, nextAttemptAt: 1 }, { name: 'image_jobs_due' });
        await db.collection('product_image_jobs').createIndex({ status: 1, leaseUntil: 1 }, { name: 'image_jobs_lease' });
        await db.collection('product_image_jobs').createIndex({ productId: 1, version: 1 }, { unique: true, name: 'image_jobs_version' });
        if (!existing.length) {
            try {
                created.push(await db.collection('products').createSearchIndex(specification));
            } catch (error) {
                if (error.code !== 20 || !/maximum number.*indexes/i.test(error.message)) throw error;
                const sharedName = env.MONGODB_PRODUCT_VECTOR_INDEX || 'products_embedding_index';
                const shared = (await db.collection('products').listSearchIndexes(sharedName).toArray())[0];
                if (!shared || shared.type !== 'vectorSearch') throw Error('No compatible shared vector index');
                const definition = structuredClone(shared.latestDefinition);
                let changed = false;
                for (const field of specification.definition.fields) {
                    const previous = definition.fields.find(value => value.path === field.path);
                    if (previous && (previous.type !== field.type || (field.type === 'vector' && previous.numDimensions !== field.numDimensions)))
                        throw Error('Existing shared index field mismatch; manual migration required');
                    if (!previous) { definition.fields.push(field); changed = true; }
                }
                if (changed) {
                    const backup = path.join(root, 'work/product-image-validation/atlas-index-before.json');
                    if (!fs.existsSync(backup)) fs.writeFileSync(backup, JSON.stringify({name:sharedName,definition:shared.latestDefinition},null,2));
                    await db.collection('products').updateSearchIndex(sharedName, definition);
                    created.push('extended:' + sharedName);
                }
            }
        }
    }
    const indexes = (await db.collection('products').listSearchIndexes().toArray()).filter(index => index.latestDefinition?.fields?.some(field => field.path === 'imageEmbedding'));
    const report = { at: new Date().toISOString(), mode: apply ? 'apply' : 'inspect', created,
        indexes: indexes.map(index => ({ name: index.name, status: index.status, queryable: index.queryable })),
        dimensions: specification.definition.fields[0].numDimensions, productDocumentsModified: false };
    fs.writeFileSync(path.join(root, 'work/product-image-validation/atlas-index.json'), JSON.stringify(report, null, 2));
    console.log(JSON.stringify(report));
})().catch(error => {
    console.error('Image index setup failed:', error.name, error.code || 'configuration-or-network'); process.exitCode = 1;
}).finally(() => client.close());
